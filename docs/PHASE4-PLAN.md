# Phase 4 実装計画: JavaScript MVP（GraalJS Adapter）

> 実装状況（2026-12-17）: **実装完了**。ユーザーの判断で全体を Java 21 へ
> 移行したうえで着手した。計画からの差異:
> - アダプタは別 Gradle サブプロジェクト `javascript-graaljs` として分離
>   （Java 21 移行後も本体の依存ゼロを維持するため）
> - DOM Binding は HostAccess のラッパー + ブートストラップ JS の
>   ファサードの二段構成（HostAccess がプロパティ形式を提供しないため）
> - ラッパー同一性の JS 側キャッシュは WeakMap ではなく Map
>   （ホストオブジェクトは WeakMap のキーにできないため）
> - ライセンスは POM で確認し、polyglot / js-language ともに UPL 1.0

第2回レビュー対応の完了後に着手する。目的は仕様書 Phase 4 の受け入れ条件:

- JavaScript を実行できる
- DOM を参照・変更できる
- JavaScript の変更が再描画される
- `document.createElement("div")` 等のサンプルが動作する

## 1. 構成と依存ライブラリ（仕様書ルール 16 の確認）

### 構成（2026-12-17 の判断メモで決定した推奨構成）

- 本体（core / dom / html / css / rendering）は **Java 17 のまま、依存ゼロを維持**する。
- GraalJS アダプタは **別 Gradle サブプロジェクト**（例: `jbk-javascript-graaljs`、
  Java 21）として分離し、`JavaScriptEngineFactory` の実装を提供する。
- 理由: 現行の GraalJS / Polyglot は JDK 21 以降が前提であり、
  本体へ直接入れると JBK 全体の最低 Java バージョンが 21 に上がってしまう。
  module-info の `requires org.graalvm.polyglot;` はアダプタ側にだけ追加する。

### 依存

- `org.graalvm.polyglot:polyglot` + `org.graalvm.polyglot:js-community`
  （同一バージョンで揃える。Maven Central で公開を確認済み、2026-12-17）
- `js`（無印）は Oracle GraalVM の GFTC ライセンスであり、
  Apache-2.0 の JBK では Community 系の `js-community` を採用する。
- **依存追加前に一次情報（各成果物の LICENSE ファイル）で最終確認する**。
  確認が取れるまで build.gradle へは追加しない。
- Truffle のモジュール解決（言語モジュールの検出方法）は実装初日に検証する。
- このサンドボックスでは Gradle デーモンが起動できないため、
  依存解決の実走確認は CI または通常環境で行う（残課題として明示）。

### Realm と DOM のライフサイクル分離（第3回レビューの提案を採用）

JavaScript の Realm（GraalVM Context）と DOM のライフサイクルは分離して管理し、
以下を設計条件として定義する:

- Page を dispose したら、対応する GraalVM Context は確実に close される。
- 破棄済み DOM への Proxy 経由のアクセスは、例外として明示的に失敗する
  （黙って成功しない）。
- 非同期タスク（タイマー等）が破棄済み Realm を操作しない
  （ロード世代管理と同じ世代チェックを Realm にも適用する）。
- Runtime 停止時に Realm が残存しない（cleanupResources の対象に含める）。
- Promise / microtask と Runtime イベントループの接続方法は、
  Phase 5 の設計時に本書へ追記する。

## 2. 実装ステップ

### Step 1: GraalJavaScriptEngine（javascript パッケージ内の adapter サブパッケージ）
- `JavaScriptEngine` / `JavaScriptEngineFactory` の実装として
  `GraalJavaScriptEngineFactory` を追加する。
- PageContext ごとに GraalVM Context を 1 つ生成する（= Realm の単位）。
- Context の権限は最小化する: allowHostAccess は NONE を基本とし、
  DOM へのアクセスは Proxy 経由のみ。allowHostClassLookup は禁止。
- evaluate / execute の例外は JavaScript 側のエラーとして
  Runtime のエラーハンドラへ報告し、Runtime を止めない。

### Step 2: Realm とグローバル
- グローバルに `window`（グローバル自身）、`document`、`console` を置く。
- `console.log/info/warn/error` は Host のコンソールコールバック
  （RuntimeConfiguration に追加）へ流す。既定はエラーハンドラと同じ扱い。

### Step 3: DOM Binding
- Java の DOM 実装を直接公開せず、Graal の ProxyObject / ProxyExecutable で
  ラップする（`DocumentProxy`、`ElementProxy`、`NodeProxy`）。
  - プロパティ: tagName、id、className、textContent、children、parentNode 等
  - メソッド: createElement、createTextNode、appendChild、removeChild、
    setAttribute / getAttribute、querySelector / querySelectorAll、
    getElementById
  - 値変換: 文字列・数値・真偽は Polyglot の標準変換、DOM ノードは
    Proxy の同一性を保つ（同一ノードは同一 Proxy を返すキャッシュを持つ）
- スレッド制約: JS の実行と DOM 操作は Runtime スレッド上でのみ行う
  （Graal Context へのアクセスを Runtime スレッドに閉じる）。

### Step 4: スクリプト実行のタイミング
- ロード完了後、Document 内の script 要素を文書順に実行する（MVP）。
- defer / async、外部スクリプトの取得（src 属性）は Step 4 の範囲外とし、
  未対応として明示する（Phase 5 以降で検討）。
- 実行後に requestRender() を呼び、DOM 変更を描画へ反映する。

### Step 5: テスト
- Unit: 値変換、Proxy の同一性、未対応 API のエラー。
- Integration: 仕様書の受け入れサンプル
  （createElement → appendChild → 描画への反映）、
  script 実行で textContent が変わるケース、
  JS 例外が Runtime を止めないケース。
- GraalJS が必要なテストは依存が解決できる環境でのみ実行し、
  それ以外では Factory が UNAVAILABLE として振る舞う既存テストを維持する。

## 3. リスクと未決事項

- GraalJS のモジュールパス対応の詳細（言語エンジンの検出に
  ServiceLoader を使う場合の module-info の記述）。
- Proxy 経由の DOM は、実ブラウザの DOM API の一部のみ。
  対応範囲は WPT Manifest（dom 領域）に追記して管理する。
- イベント連携（addEventListener、クリックで JS が動く）は
  Phase 5 の EventTarget 実装とあわせて行う。本 Phase では
  「ロード時実行 + DOM 操作 + 再描画」までを完了条件とする。
