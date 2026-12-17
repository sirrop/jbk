# 実装状況レポート（仕様書 17 章の調査報告）

最終更新: 2026-12-17

## 現在の実装状況

| Phase | 状況 | 備考 |
|---|---|---|
| Phase 0 基盤設計 | 完了 | パッケージ構成・公開 API・ライフサイクル・テスト環境 |
| Phase 1 Runtime MVP | 完了 | 受け入れ条件を単体テストで担保（下記） |
| Phase 2 HTML / DOM MVP | 完了（部分対応） | 受け入れ条件サンプルをテスト化。対応範囲は conformance/wpt-manifest.yaml |
| Phase 3 CSS / Rendering MVP | 完了（部分対応） | Parser / Cascade / Computed Style / Block Layout / Paint を実装し、Runtime の描画パイプラインへ接続。受け入れ条件（文字・背景・ブロック描画）を統合テストで担保 |
| Phase 4 JavaScript MVP | 未着手 | 抽象化（JavaScriptEngine / Factory）のみ |
| Phase 5 Web API / 拡張 | 未着手 | 仕様追補で定義済み |
| Phase 6 標準準拠の拡大 | 未着手 | Flexbox / Grid / WPT 導入 |

## 既存のクラス・インターフェース（主要なもの）

- core: `Runtime`（final、内部 Page は非公開）、`RuntimeConfiguration`（DI の集約）、
  `RuntimeState`、`PageState`、`JbkPage`（Host 向け Facade）、`PageContext`（SPI 向け）
- event: `Event`、`Events`（Mouse/Keyboard/Resize/Timer/Custom）、`EventQueue`、`EventHandler`
- rendering: `Canvas`、`Renderer`、`DisplayList`（描画命令の中間層）
- scheduler: `Scheduler`、`RuntimeScheduler`（タスクは Runtime スレッドで実行）
- javascript: `JavaScriptEngine`、`JavaScriptEngineFactory`（抽象化のみ）
- dom: `Node`、`Document`、`Element`、`Attr`、`Text`、`Comment`、`NodeList`、
  `DocumentFragment`、`DocumentType` と各 `*Impl` 実装（Phase 2）
- html.tokenizer: `HtmlTokenizer`、`Token`
- html.parser: `HtmlParser`（Tree Construction 部分実装）、`HtmlSerializer`
- css.selector: `Selector`（基本セレクタ + コンビネータ）
- utils: `Preconditions`

## 依存ライブラリ

- 本体: 依存なし（JDK 標準のみ）。GUI フレームワーク・JS エンジンへの依存なし。
- テスト: JUnit 5（junit-bom 5.10.3）のみ。
- ライセンス: 本体は Apache License 2.0。JUnit は EPL-2.0（テストスコープ）。

## ビルドシステム

- Gradle（`build.gradle` / `settings.gradle`）。Java 17。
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

## 実装上の問題点

- HTML Tree Construction は部分実装であり、未対応範囲が残る
  （docs/WPT.md の一覧参照）。WPT の本格取り込みは未実施。
- NodeList は一部スナップショット意味論で、完全な Live ではない。
- Rendering は DisplayList の枠のみで、Layout / Paint は未実装。
- JavaScript は未接続のため、現状の JBK はスクリプトを実行できない。

## 最初に着手すべき作業（次の順序）

1. Phase 4: GraalJS Adapter（ライセンス確認のうえ依存追加）、
   Realm、DOM Binding、Console、Event Binding。
2. あわせて DOM 変更通知（onMutation）を Style Invalidation へ接続し、
   ロード時フルパイプラインから増分更新へ移行する。
