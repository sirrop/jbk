# 実装状況レポート（仕様書 17 章の調査報告）

最終更新: 2026-12-17

## 現在の実装状況

| Phase | 状況 | 備考 |
|---|---|---|
| Phase 0 基盤設計 | 完了 | パッケージ構成・公開 API・ライフサイクル・テスト環境 |
| Phase 1 Runtime MVP | 完了 | 受け入れ条件を単体テストで担保（下記） |
| Phase 2 HTML / DOM MVP | 完了（部分対応） | 受け入れ条件サンプルをテスト化。対応範囲は conformance/wpt-manifest.yaml |
| Phase 3 CSS / Rendering MVP | 完了（部分対応） | Parser / Cascade / Computed Style / Block Layout / Paint を実装し、Runtime の描画パイプラインへ接続。受け入れ条件（文字・背景・ブロック描画）を統合テストで担保 |
| Phase 4 JavaScript MVP | 完了（部分対応） | GraalJS アダプタ（別モジュール javascript-graaljs）、Realm、DOM Binding、Console、ロード時スクリプト実行。イベント連携・タイマー等は Phase 5 |
| Phase 5 Web API / 拡張 | 進行中（Step 1–6 完了） | JsHostBridge、DOM EventTarget、タイマー、JS リスナー連携、Host 入力 → DOM dispatch、Focus Model と KeyboardEvent を実装。Fetch、requestAnimationFrame、Window API、フォーム API が未着手 |
| Phase 6 標準準拠の拡大 | 未着手 | Flexbox / Grid / WPT 導入 |

## 既存のクラス・インターフェース（主要なもの）

- core: `Runtime`（final、内部 Page は非公開）、`RuntimeConfiguration`（DI の集約）、
  `RuntimeState`、`PageState`、`JbkPage`（Host 向け Facade）、`PageContext`（SPI 向け）
- event: `Event`、`Events`（Mouse/Keyboard/Resize/Timer/Custom）、`EventQueue`、`EventHandler`
- rendering: `Canvas`、`Renderer`、`DisplayList`（描画命令の中間層）
- scheduler: `Scheduler`、`RuntimeScheduler`（タスクは Runtime スレッドで実行）
- javascript: `JavaScriptEngine`、`JavaScriptEngineFactory`（本体は SPI のみ）
- javascript-graaljs（別モジュール）: `GraalJavaScriptEngineFactory`、
  `GraalJavaScriptEngine`、`JsDocument`、`JsElement`、`JsNode`、`JsConsole`
  （GraalVM Polyglot 24.1.2、UPL 1.0）
- dom: `Node`、`Document`、`Element`、`Attr`、`Text`、`Comment`、`NodeList`、
  `DocumentFragment`、`DocumentType` と各 `*Impl` 実装（Phase 2）
- html.tokenizer: `HtmlTokenizer`、`Token`
- html.parser: `HtmlParser`（Tree Construction 部分実装）、`HtmlSerializer`
- css.selector: `Selector`（基本セレクタ + コンビネータ）
- css.tokenizer / css.parser: `CssTokenizer`、`CssParser`
- css.style / css.cascade: `ComputedStyle`、`StyleEngine`（Cascade）
- css.layout: `BlockLayout`、`LayoutBox`（TextRun 対応）
- utils: `Preconditions`

## 依存ライブラリ

- 本体: 依存なし（JDK 標準のみ）。GUI フレームワーク・JS エンジンへの依存なし。
- テスト: JUnit 5（junit-bom 5.10.3）のみ。
- ライセンス: 本体は Apache License 2.0。JUnit は EPL-2.0（テストスコープ）。

## ビルドシステム

- Gradle（`build.gradle` / `settings.gradle`）。Java 21（2026-12-17 に 17 から移行）。
- Gradle Wrapper は未同梱（初回に `gradle wrapper` で生成する）。
- 注意: 開発用サンドボックス環境では Gradle デーモンが起動できないため、
  テスト検証は javac + JUnit Platform Console で代替している。
  通常環境での `gradle test` の確認は今後の課題として明示する。

## 既存設計と仕様書の差異・判断事項

1. `PageContext` は public クラスである。仕様書 3.5 の「PageContext を Host へ
   公開してはならない」は「JbkPage から到達可能にしない」と解釈し、
   JbkPage は PageContext を返さない。PageContext 自体は JavaScript
   バインディング等の SPI 実装が参照するため public としている。
2. Phase 1 の `load(URI)` は file / http(s) の取得を実装した。
   ネットワークアクセス制御（仕様書 13）は Phase 5 の Fetch とあわせて強化する。
3. DOM の変更通知（Invalidation）は `NodeImpl#onMutation` のフックまでで、
   Style Invalidation への接続は未実施。現状はロード時にパイプライン全体を
   実行する方式（フルレイアウト・フル描画）であり、部分更新は今後の課題。
4. テーブルのレイアウトは table-cell をブロックとして扱う簡略化をしている。

## コードレビュー対応（2026-12-17）

外部レビューで指摘された基盤の問題に対応した。変更前後の差異:

| # | 指摘 | 対応 | 設計上の差異 |
|---|---|---|---|
| 1 | Runtime.stop() の状態遷移不整合 | start 前の stop で TERMINATED へ遷移。join タイムアウト時は生存を確認し、生存中は TERMINATED と宣言せず STOPPING のままエラーを報告。ループの異常終了は Error 系も FAILED にする | 状態は「確認できた事実」だけを宣言するようになった |
| 2 | insertBefore(node, node) で例外 | DOM Standard の pre-insert に沿い、reference の読み替えを実装。replaceChild(self, self) も no-op に | DOM 基本操作の意味論が標準準拠に近づいた |
| 3 | 自己終了タグの誤処理 | HTML 要素では自己終了スラッシュを無視し、常にスタックへ積む | `<div/>Hello` が正しく div の子になる |
| 4 | fetch が Runtime スレッドを占有 | 取得を専用 I/O Executor へ分離し、結果のみ Runtime スレッドへ戻す。ロード世代管理で古い結果・破棄後の結果を破棄、Future のキャンセル対応 | Page のロードが非同期化され、イベントループが通信で止まらない |
| 5 | URI 制限・サイズ制限なし | スキームは http/https/file のみ、レスポンス上限 5MiB、Content-Type の charset 対応 | セキュリティ方針（仕様書 13）の初期実装が入った |
| 6 | EventQueue / Scheduler の競合 | close/offer と schedule/shutdown をそれぞれロックで原子的化。Scheduler に起床コールバックを追加し、Runtime は内部 WakeupEvent で即時起床（Host へは配送しない） | ポーリング依存が減り、競合ウィンドウが消えた |
| 7 | scheduler パッケージの公開 | module-info から export を外し、内部実装に統一 | 公開 API / SPI / 内部実装の境界が明確になった |
| 8 | DOM の制約・所有文書 | 子孫への ownerDocument 伝播（adopt）、Document の階層制約（要素は 1 つ、テキスト不可、doctype は 1 つで要素より前）、子を持てないノードへの挿入禁止。あわせて Node インターフェースに insertBefore と getOwnerDocument が欠けていたのを発見し追加 | 公開 DOM API が DOM Standard の形に揃った |

各修正には再現・回帰テストを追加した（RuntimeLifecycleRegressionTest /
DomRegressionTest / SelfClosingTagTest / PageAsyncLoadTest /
EventQueueConcurrencyTest / SchedulerConcurrencyTest）。
テスト総数は 105 件、全合格。

補足: この開発サンドボックスでは loopback TCP が制限されており
（接続が傍受され HTTP が不安定）、低速ネットワークのテストは
プロトコルハンドラで遅延 I/O を再現している。CI（通常環境）では
実 HTTP でも動作する設計だが、テスト自体は環境に依存しない形にした。

CI として GitHub Actions（Java 17 + Gradle build）のワークフロー
（.github/workflows/build.yml）を用意した。ただし GitHub 連携の権限に
workflows が含まれておらず、API 経由では push できなかった（403）。
リポジトリへの反映は、ユーザーが Web から追加するか連携権限の付与が必要。
Gradle Wrapper はこのサンドボックスで Gradle デーモンが起動できないため
未生成であり、通常環境で `gradle wrapper` を実行して追加することが残課題。

## 第2回コードレビュー対応（2026-12-17）

| # | 指摘 | 対応 |
|---|---|---|
| 1 | インライン要素のスタイルが失われる | 行を TextRun（スタイル付きラン）の列で保持するよう変更。Painter はランごとに DrawText を発行する。あわせて要素境界で空白が消える不具合も修正 |
| 2 | 文字幅計算が近似的すぎる | TextMeasurer 抽象と FontDescriptor を導入。レイアウトは計測をこの抽象に依存し、Host が RuntimeConfiguration から差し替え可能に。DrawText にもフォント情報を追加し、計測と描画で同じ指定を共有する。既定実装は近似であることを明示 |
| 3 | CSS Parser が CSS Syntax に未到達 | CssTokenizer を新設し Parser と責務分離。文字列・コメント・エスケープをトークナイザーが原子化し、文字列中の波括弧等で構文が崩れなくなった |
| 4 | resize 後に再レイアウトされない | resize で Style / Layout / Paint を再実行する。あわせて READY への遷移を描画完了後に変更し、「READY = 描画済み」を保証 |
| 5 | FAILED 時のリソース解放 | cleanupResources() を正常・異常停止の共通処理にし、EventQueue / Scheduler / I/O Executor を解放する |
| 6 | 状態確認とタスク投入の競合 | enqueueTask と createPage の状態確認と処理を stateLock で原子化 |
| 7 | STATUS.md の記載矛盾 | Rendering の現状記述を実態に合わせて修正（本節の追加を含む） |
| 8 | Gradle Wrapper / CI | ワークフローは用意済みだが連携権限（workflows）不足で未反映。Wrapper は jar がバイナリのためテキスト転送の連携では追加できず、通常環境での `gradle wrapper` 実行が残課題（ユーザー側作業） |

テスト総数は 116 件、全合格。

## Phase 5 Step 8 実装（2026-12-17、Fetch）

- 設計は docs/PHASE5-STEP8-DESIGN.md。fetch() は Promise を返し、I/O は
  JsHostBridge.fetch が I/O スレッドで実行、完了は Runtime スレッドへ戻る
  （世代が変われば破棄）。相対 URL は Page の現在位置で解決する。
- 制約はページロードと共有: スキーム http/https/file、タイムアウト 10 秒、
  上限 5MB。メソッドは GET / HEAD のみ（ボディ送信は未実装と明示）。
  HTTP エラーステータスは reject せず ok=false で解決する。
- Response は status / statusText / ok / url / headers.get / text() / json()。
  本文は全量メモリ保持（ストリーミング未実装）。CORS・認証情報は未実装と明示。
- テスト: 本体 155 件 + アダプタ 20 件、全合格。

## Phase 5 Step 7 実装（2026-12-17、requestAnimationFrame）

- JsHostBridge に requestAnimationFrame / cancelAnimationFrame を追加。
  Page 実装は 16ms フレームで Scheduler に投入し、同一フレームのコールバックを
  登録順にまとめて実行してから描画する（Issue #18 の集約と同じ枠組み）。
- アダプタはコールバックへ DOMHighResTimeStamp 相当（Realm 生成からの
  経過ミリ秒、数値）を渡す。再帰登録（アニメーションループ）、
  cancelAnimationFrame、Realm 終了時の全解除を実装。
- テスト: 本体 154 件 + アダプタ 19 件、全合格。

## Phase 5 Step 6 実装（2026-12-17、Focus Model と KeyboardEvent）

設計は docs/PHASE5-STEP6-DESIGN.md。

- フォーカスの状態と遷移イベントは DocumentImpl が管理する。
  `Document.getActiveElement()`、`Element.focus()` / `blur()` を追加。
  遷移時は blur → focusout（旧）→ focus → focusin（新）の順に発火する。
- フォーカス可能要素とタブ順序（正の tabindex 昇順 → 文書順）を実装。
  クリック（mousedown / click）でフォーカスが移り、フォーカス不可の場所では
  body に戻る。Tab は keydown を dispatch し、preventDefault されなければ移動する。
- `dom.KeyboardEvent`（key と修飾キー）を新設し、キーボード入力の配送先を
  body 固定から activeElement に変更した。JS 側は `document.activeElement`、
  `element.focus()` / `blur()`、イベントの key / code / 修飾キーを公開。
- 未実装として明示: relatedTarget、KeyboardEvent の code（Host に情報なし）と
  JS コンストラクタ、IME・キー入力の既定動作（文字入力）。
- 既知の制約: インライン要素はレイアウトで独自のボックスを生成しないため、
  ヒットテストでは行ボックスの所有要素（多くは body）が対象になる。
  クリックでフォーカスを移すにはブロックレベルのボックスが必要で、
  これはレイアウト側の今後の課題。
- テスト: 本体 154 件 + アダプタ 18 件、全合格。

## 第9回コードレビュー対応（2026-12-17、評価 B+）

| Issue | 内容 | 対応 |
|---|---|---|
| #15 (P1) | URI ロード中に旧 Document へ入力配送される | doLoadUri の開始時に lastLayoutRoot をクリアし、handleHostEvent は READY 以外で Mouse / Keyboard を配送しないよう変更（Resize はサイズ適用のみロード中も可）。遅い HTTP 取得中にクリックしても旧 DOM へ届かないことをテストで検証 |
| #16 (P2) | アクティブ Page 破棄後に配送先が復旧しない | Runtime が生成順リストを保持し、アクティブ Page の破棄時に直近の未破棄 Page へ復旧。複数 Page の生成・破棄テストを追加 |
| #17 (P2) | Host 入力のテスト不足 | ロード中・複数 Page・復旧のケースを HostInputDispatchTest に追加（計 7 件） |
| #18 (P2) | mousemove ごとのフル再描画 | 描画要求の集約を導入: 入力イベントと JsHostBridge 経由の要求は 16ms フレーム間隔で Scheduler に投入し、バーストを 1 回にまとめる（30 回の mousemove で追加描画 5 回以下をテストで検証）。ロード経路の即時描画は READY 意味論のため維持。Dirty Flag による描画省略は Invalidation 接続後の課題として残す |

テスト: 本体 150 件 + アダプタ 17 件、全合格。
次の大きなテーマはレビュー助言どおり Focus Model（Step 6）。

## 第8回コードレビュー対応（2026-12-17、評価 B+）

| Issue | 内容 | 対応 |
|---|---|---|
| #10 (P1) | 0ms タイマーの登録競合（PageJsBridge） | 登録状態（TimerState）を Scheduler 投入前に台帳へ確立する方式に変更。キャンセルは状態フラグ＋ Cancellable の二重管理。0ms タイマー 200 件の全発火、interval の反復とキャンセル停止、再ロード後の世代遅れを JsHostBridgeTimerTest で検証 |
| #11 (P2) | Event 再 dispatch 時に伝播停止フラグが残る | beginDispatch で stopPropagation / stopImmediatePropagation を解除。defaultPrevented は仕様どおりリセットしない。回帰テスト追加 |
| #12 (P2) | Target フェーズの実行順序 | レビュー判断により capture → non-capture の順に変更し、既存テストの期待値も合わせて修正。なお現行 DOM Standard は Target フェーズを登録順一律としており、本実装はレビュー判断を優先した意図的な相違としてここに明記する |
| #13 (P2) | dispatch 中に削除されたリスナーが実行される | スナップショット反復は維持し、呼び出し直前に現行の登録状態を確認して削除済みをスキップ。回帰テスト追加 |
| #14 (P2) | WPT Manifest の Test262 項目が古い | not_supported からイベント連携・タイマー・microtask 統合を外し、ECMAScript 適合性（Test262）と Web API 適合性（dom/events、html/webappapis）を区別する注記を追加 |

テスト: 本体 143 件 + アダプタ 16 件、全合格。
次は Phase 5 Step 5（Host 入力 → DOM dispatch、設計案承認済み）に進む。

## 第7回コードレビュー対応（2026-12-17、評価 A−）

| Issue | 内容 | 対応 |
|---|---|---|
| #9 (P2) | FinalizationRegistry が新しいキャッシュエントリを削除する競合 | finalizer で現在の WeakRef を確認し、新しいファサードが生存していれば削除しないよう修正。WeakRef / FinalizationRegistry が GraalJS 24.1.2 で利用可能であることをテストで明示（未対応環境では強参照フォールバックとなり、その場合は Realm の寿命＝ロード単位に bounded される） |
| − (P2) | STATUS.md 冒頭の古い実装状況 | Phase 4 の行と主要クラス一覧（javascript-graaljs、CSS 各層）を現状に合わせて更新 |

Phase 5 の進め方として、イベントループ統合の設計書
（docs/PHASE5-DESIGN.md）を作成した。実装は設計レビュー後に着手する。

## Phase 5 実装（2026-12-17、設計承認後）

設計書 docs/PHASE5-DESIGN.md の Step 1–4 を実装した。

| Step | 内容 | 状況 |
|---|---|---|
| 1 | JsHostBridge SPI（javascript パッケージ）と Page 実装。ロード世代ごとの生成、RuntimeScheduler 裏付け、コールバック後の再描画要求 | 完了 |
| 2 | dom.Event / EventTarget / EventListener と伝播アルゴリズム（capture → target → bubble、stopPropagation / stopImmediatePropagation、once、preventDefault）。リスナー例外は伝播を続け、完了後に EventDispatchException で報告 | 完了 |
| 3 | アダプタの setTimeout / setInterval / clearTimeout / clearInterval。microtask（Promise）が次のマクロタスクより前に消化されることを統合テストで確認 | 完了 |
| 4 | アダプタの addEventListener / removeEventListener / dispatchEvent と Event コンストラクタ。Realm の close 時にタイマーとリスナーをすべて解除。古い Realm のタイマーが発火しないことを統合テストで確認 | 完了 |
| 5 | Host 入力 → DOM dispatch（LayoutBox ヒットテスト） | 完了（第8回レビュー対応の後） |

テスト: 本体 140 件 + アダプタ 16 件、全合格
（検証は javac + JUnit Platform Console。Gradle 実行は従来どおり未確認）。

### Step 5 の内容（設計案承認済みの方針で実装）

- Runtime は Mouse / Keyboard / Resize を Host ハンドラへ配送する前に、
  アクティブ Page（最後に生成された未破棄の Page）へも配送する。Host ハンドラは併存。
- Page は直近の LayoutBox を保持し（ロード開始・dispose でクリア）、
  最深ボックス・描画逆順・visibility: hidden 除外でヒットテストする。
  TEXT_LINE の所有要素、範囲外は body → Document の順に対象を決める。
- 変換: mouse-down/up/click/move → mousedown/mouseup/click/mousemove
  （dom.MouseEvent に clientX / clientY / button）、key-down/up/press →
  keydown/keyup/keypress（対象は body、フォーカス管理は未実装）、
  resize は Page サイズ更新＋再描画。dispatch 後は再描画する。
- 未実装として明示: 複数 Page のフォーカス切替、キーボードフォーカスと
  key の値の公開、既定動作（リンク遷移・フォーム送信）、dblclick /
  contextmenu / Pointer Events。
- テスト: 本体 147 件 + アダプタ 17 件、全合格（座標ヒット、重なり順、
  範囲外 → body、キーボード → body、JS リスナーへの clientX 伝達）。

## 第6回コードレビュー対応（2026-12-17、評価 A−）

Issue 候補 4 件を GitHub Issues #5〜#8 として登録し、#5〜#7 に対応した。

| Issue | 内容 | 対応 |
|---|---|---|
| #5 (P2) | DOM Wrapper Cache のメモリリーク | Java 側は値を WeakReference 化。同一性はノードごとの binding ID（値は Node を参照しない WeakHashMap）で管理し、JS 側は WeakRef + FinalizationRegistry で到達不能なファサードを保持しない構造に変更 |
| #6 (P2) | GraalJS 初期化失敗時の Context 解放漏れ | 初期化処理を try-catch で囲み、失敗時は Context を close してエンジンを閉状態にする |
| #7 (P2) | README / WPT.md の記述更新 | manifest を基準に、JavaScript・CSS Syntax・Cascade/Layout の現状記述を実態へ統一 |
| #8 (P2) | Gradle Wrapper / CI 整備 | **未完了（連携権限）**: ワークフローファイルの作成を push-files と Contents API の両方で試行したが、いずれも 403（workflows 権限不足）。Wrapper jar もバイナリのため追加できない。Issue は Open のまま残し、通常環境での作業とする |

テスト総数は本体 133 件 + アダプタ 9 件、全合格。

## 第5回コードレビュー対応（2026-12-17、評価 A−）

レビューの Issue 候補 4 件は GitHub Issues #1〜#4 として登録し、すべて対応した。

| Issue | 内容 | 対応 |
|---|---|---|
| #1 (P1) | Realm の再ロード時ライフサイクル | ロードごとにエンジンを閉じて作り直すよう変更（Realm の寿命 = ロード単位）。前のページのグローバルが漏れないことをアダプタ統合テストで担保 |
| #2 (P2) | CSS HASH トークンのエスケープ開始判定 | `#` の後に有効なエスケープが続く場合も HASH トークンとして認識するよう修正 |
| #3 (P2) | Java 21 のターゲット互換性設定 | 移行時の残りだった targetCompatibility = 17 を発見し 21 に修正。本体・アダプタ双方に toolchain（21）を明示 |
| #4 (P2) | STATUS.md の実装状況更新 | 「最初に着手すべき作業」を Phase 5 前提に更新し、本節を追加 |

テスト総数は本体 133 件 + アダプタ 8 件、全合格。

## 第4回コードレビュー対応（2026-12-17）

第4回レビューはコミット 1f69dbd 時点のもので、その後に Java 21 移行と
Phase 4 実装（8552c85）が入ったため、モジュール構成への指摘
（サブプロジェクト化の明文化）は実装側で解消済み。残りの指摘に対応した。

| # | 指摘 | 対応 |
|---|---|---|
| 1 | エスケープ処理で文字列と識別子の規則が混同 | consumeEscapeInString / consumeEscapeInIdentifier に分離。識別子では改行が続くバックスラッシュは有効なエスケープではなく、識別子はそこで終了する |
| 2 | CRLF の行継続が BAD_STRING になる | 行継続で CRLF を一組として消費するよう修正。あわせて文字列内の生の CR / FF も改行として BAD_STRING 判定に含めた |
| 3 | 空白判定が Java の isWhitespace | CSS Syntax の 5 文字（TAB / LF / FF / CR / SPACE）専用の isWhitespace に統一。Selector 側の空白スキップも同じ定義に合わせた |
| 4 | ハイフン + エスケープの識別子を開始できない | isIdentStartAt を would-start-an-identifier 相当に書き換え、`-\31 23` 等を認識する |
| 5 | Phase 4 計画の構成記述の曖昧さ | Step 1 の記述を実際のサブプロジェクト構成に合わせて修正 |

テスト総数は本体 131 件 + アダプタ 7 件、全合格。

## Java 21 移行と Phase 4 実装（2026-12-17）

ユーザーの判断により全体を Java 21 へ移行した（build.gradle、CI 案、README）。
あわせて Phase 4（JavaScript MVP）を実装した。

- 構成: 本体は依存ゼロを維持し、GraalJS アダプタは Gradle サブプロジェクト
  `javascript-graaljs`（別モジュール `com.github.jbk.javascript.graaljs`）に分離。
- 依存: `org.graalvm.polyglot:polyglot:24.1.2`（コンパイル）と
  `org.graalvm.polyglot:js-community:24.1.2`（実行時）。
  ライセンスは Maven Central の POM で確認: polyglot / js-language ともに
  **UPL 1.0**（許容的ライセンス、Apache-2.0 と両立）。
- Realm: PageContext ごとに GraalVM Context を 1 つ生成。HostAccess は
  EXPLICIT、クラス検索禁止、IO なし、スレッド生成禁止。
- DOM Binding: Java 実装は直接公開せずラッパー経由。HostAccess は
  プロパティ形式のアクセスを提供しないため、`textContent` や
  `document.body` 等のプロパティ API はブートストラップ JS の
  ファサードで定義する（同一性は Java 側・JS 側双方のキャッシュで保持）。
- Page はロード時にインライン script を文書順に実行し、結果を描画へ反映する。
  外部スクリプト（src）、defer / async は未対応として明示的にスキップする。
- ライフサイクル: Page dispose で Context を close。閉じた Realm への
  アクセスは IllegalStateException で明示的に失敗する。
- 検証環境の注意: このサンドボックスでは GraalJS はフォールバック
  ランタイム（インタプリタ実行）で動作した。性能特性は GraalVM JDK 上と異なる。
- テスト: 本体 126 件 + アダプタ 7 件、全合格
  （アダプタのテストは Graal の jar を Maven Central から取得して実行）。

未対応（Phase 5 以降）: イベント連携（addEventListener）、setTimeout 等の
タイマー、Promise / microtask とイベントループの接続、外部スクリプトの取得。

## 第3回コードレビュー対応（2026-12-17）

| # | 指摘 | 対応 |
|---|---|---|
| 1 | CssTokenizer が末尾バックスラッシュで無限ループ | consumeEscape() を新設し、末尾の単独バックスラッシュでも必ず消費が進むよう修正。文字列側の範囲外アクセスも解消。全分岐で「消費するか終了する」ことを確認し、タイムアウト付き回帰テストを追加 |
| 2 | CSS エスケープのトークン化が不十分 | 16 進数エスケープ（最大 6 桁 + 直後の空白 1 つ）を正しく消費するよう整理。デコード自体は未対応のまま（原文保持）だが、未対応構文でもトークン境界は壊れない |
| 3 | font-style が描画命令にない | DrawText に fontStyle を追加し、FontDescriptor の情報をそのまま伝播 |
| 4 | 宣言分割が波括弧深度を考慮しない | 括弧・波括弧・角括弧の深度をすべて見て ';' を判定。カスタムプロパティの波括弧値でも分割されないことをテストで担保 |
| 5 | Realm と DOM のライフサイクル分離（提案） | Phase 4 計画に設計条件として明記（dispose 時の Context close、破棄済み DOM へのアクセス失敗、世代チェック、停止時の残存防止） |

テスト総数は 123 件、全合格。

## 実装上の問題点

- HTML Tree Construction は部分実装であり、未対応範囲が残る
  （docs/WPT.md の一覧参照）。WPT の本格取り込みは未実施。
- NodeList は一部スナップショット意味論で、完全な Live ではない。
- Rendering は Phase 3 で Layout / Paint まで実装済みだが、
  描画はロード時とリサイズ時のフルパイプライン実行のみで、
  増分更新（Invalidation の伝播）は未実装。
- テキスト計測の既定実装は近似（ASCII 0.5em / その他 1.0em）であり、
  実フォントのメトリクスではない。Host が TextMeasurer を差し替える前提。
- JavaScript は Phase 4 で接続済みだが、イベント連携・タイマー・
  Promise / microtask・外部スクリプトは未実装（Phase 5）。

## 最初に着手すべき作業（次の順序）

1. Phase 5: Web APIs（EventTarget とイベント伝播、setTimeout / setInterval、
   Promise / microtask とイベントループの接続、外部スクリプトの取得）。
2. あわせて DOM 変更通知（onMutation）を Style Invalidation へ接続し、
   ロード時フルパイプラインから増分更新へ移行する。
