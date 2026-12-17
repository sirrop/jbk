# Phase 5 設計: イベントループ統合と Web APIs

第7回レビューの助言に従い、機能を個別に実装する前に、
JavaScript の実行モデルと Runtime イベントループの統合方式を先に定義する。

## 1. 前提（現状）

- Runtime は専用スレッドと EventQueue を持ち、すべての Page 処理は
  Runtime スレッドで実行される。JavaScript の実行も Runtime スレッドに閉じている。
- Realm（GraalVM Context）の寿命はロード単位（ロードごとに再生成）。
- RuntimeScheduler は期限付きタスクを Runtime スレッドで実行し、
  投入時にイベントループを起床させる仕組みがある。
- GraalJS は Promise のジョブキューを内部に持ち、評価（eval）の
  完了時点で microtask を消化する。

## 2. タスクモデル

### 2.1 マクロタスク（タスク）

Runtime のタスクキューで処理される作業単位。発生源は以下に限定する。

- ページロードとスクリプト評価
- Host 入力イベント（EventQueue 経由）
- タイマー（setTimeout / setInterval の満了）
- ネットワーク完了（I/O スレッドからの結果反映）
- 描画（Style → Layout → Paint）

### 2.2 microtask checkpoint

規則: **JavaScript を実行したタスクの直後に microtask checkpoint を置く。**
次のマクロタスクと描画は、microtask が空になってから実行する。

実装上の担保: GraalJS は eval およびホストからの関数呼び出し
（Value の execute）の完了時に内部ジョブキューを消化する。
したがって「JS を呼ぶ箇所」をすべて Graal の呼び出し境界に揃えれば、
checkpoint は呼び出しの戻り時点で自動的に満たされる。
JBK 側で独自の microtask キューは持たない（二重管理は Promise の
意味論を壊すため）。

### 2.3 描画のタイミング

- JS を実行したタスク（スクリプト評価、イベントリスナー、タイマー
  コールバック）の完了後に、Page が再描画を要求する。
- 連続するタスクでの再描画の合体（coalescing）は Phase 5 の範囲外とし、
  現行どおりタスクごとのフルパイプラインで開始する。

## 3. ホストブリッジ SPI（新規）

アダプタは Runtime の内部（Scheduler や Page）に直接触れない。
代わりに `com.github.jbk.javascript` に SPI を追加し、Page が実装して
PageContext 経由でエンジンへ渡す。

```java
public interface JsHostBridge {
    /** Runtime スレッドで delayMs 後に callback を実行する。戻り値はタイマー ID。 */
    long scheduleTimer(Runnable callback, long delayMs, boolean repeat);
    void cancelTimer(long timerId);
    /** 現在の描画パイプラインの再実行を要求する。 */
    void requestRender();
    /** このブリッジ（= Realm）が現行のロード世代かどうか。 */
    boolean isCurrentGeneration();
}
```

- Page の実装は RuntimeScheduler に裏付けられ、コールバック完了後に
  requestRender を自動で要求する（タイマー経由の DOM 変更を描画へ反映）。
- 世代チェック: ロードごとにブリッジを作り直す。古い Realm のタイマーは
  世代不一致で破棄され、破棄済み Realm を操作しない（Phase 4 の設計条件の継続）。
- setTimeout の ID は Web と同様に数値で、アダプタ側で管理する
  （ブリッジの ID と 1:1 対応させる）。

## 4. DOM イベント

### 4.1 配置

- `com.github.jbk.dom.Event`: DOM 標準の Event（type、bubbles、cancelable、
  target、currentTarget、eventPhase、defaultPrevented、timeStamp、
  preventDefault / stopPropagation / stopImmediatePropagation）。
  Host 向けの `com.github.jbk.event.Event`（入力イベントの記録型）とは別物であり、
  混同を避けるため相互変換は Page が担う。
- `com.github.jbk.dom.EventTarget`: addEventListener / removeEventListener /
  dispatchEvent。Node がこれを実装する（Document、Element も Node 経由）。

### 4.2 伝播アルゴリズム（DOM Standard の要約）

1. 対象から Document までの伝播経路を構築する。
2. Capture フェーズ: 経路を逆順に辿り、capture リスナーを呼ぶ。
3. Target フェーズ: 対象のリスナーを登録順に呼ぶ（capture / bubble を区別しない）。
4. Bubble フェーズ: bubbles が true の場合のみ、経路を順に辿り bubble リスナーを呼ぶ。
5. stopPropagation は以降のノードへの伝播を止め、stopImmediatePropagation は
   同一ノードの残りリスナーも止める。例外はエラーハンドラへ報告し、伝播は継続する。

### 4.3 JavaScript バインディング

- ファサードに addEventListener / removeEventListener / dispatchEvent を追加する。
- イベントオブジェクトはホストラッパー `JsEvent` で公開する
  （type、target、currentTarget、preventDefault 等）。
- リスナーの同一性は JS 関数の Value の同一性で判定する（removeEventListener 用）。
- **Realm 終了時の後始末**: JS リスナーは DOM ノード側に JS の Value を保持させる。
  エンジンは自らが登録したリスナーの一覧を持ち、close() 時にすべて解除する。
  これにより、破棄済み Realm の Value が DOM に残留しない。

### 4.4 Host 入力イベントとの接続

- Host の Mouse / Keyboard イベントは Page が受け取り、DOM イベントへ変換して
  dispatch する。
- クリックの対象要素は、直近の LayoutBox ツリーに対するヒットテストで決める
  （Page が最後のレイアウト結果を保持する）。ヒットテストは Phase 5 の
  後段ステップとし、初段では Document / body への dispatch から始める。

## 5. 実装ステップ

| Step | 内容 | 主なテスト |
|---|---|---|
| 1 | JsHostBridge SPI と Page 実装（タイマーの裏付けと世代管理） | フェイクエンジンでの世代・破棄テスト |
| 2 | dom.Event / EventTarget と伝播アルゴリズム（Java 側） | capture / target / bubble、stopPropagation、once の単体テスト |
| 3 | アダプタ: setTimeout / setInterval / clearTimeout / clearInterval | 統合テスト（タイマーで DOM 変更 → 再描画） |
| 4 | アダプタ: addEventListener と JsEvent、close 時のリスナー解除 | クリック相当の dispatch でリスナーが動くこと、再ロード後に旧リスナーが残らないこと |
| 5 | Host 入力 → DOM dispatch（ヒットテスト含む） | 座標指定のマウスイベントで対象要素のリスナーが呼ばれること |

Promise は GraalJS 内蔵のため Step 対象外とするが、Step 3 / 4 の
コールバック完了時に microtask が消化されること（2.2 の規則）を
統合テストで確認する（例: タイマーコールバック内の Promise.then が
次のマクロタスクより前に実行される）。

## 6. 検討した代替案

- **microtask キューを JBK 側で実装する**: GraalJS のジョブキューと二重管理になり、
  Promise の意味論とずれるため不採用。
- **タイマーをアダプタ内で完結させる**（java.util.Timer 等）: Runtime スレッド
  以外から JS を呼ぶことになり、スレッド制約と世代管理が崩れるため不採用。
  必ず JsHostBridge 経由で Runtime スレッドに戻す。
- **イベントを Host の Event レコードと共通化する**: 入力イベント（Host の関心）と
  DOM イベント（Web の関心）は意味論が異なるため分離し、変換は Page が担う。
