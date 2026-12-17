# 実装状況レポート（仕様書 17 章の調査報告）

最終更新: 2026-12-17

## 現在の実装状況

| Phase | 状況 | 備考 |
|---|---|---|
| Phase 0 基盤設計 | 完了 | パッケージ構成・公開 API・ライフサイクル・テスト環境 |
| Phase 1 Runtime MVP | 完了 | 受け入れ条件を単体テストで担保（下記） |
| Phase 2 HTML / DOM MVP | 完了（部分対応） | 受け入れ条件サンプルをテスト化。対応範囲は conformance/wpt-manifest.yaml |
| Phase 3 CSS / Rendering MVP | 未着手 | Selector の基本部分のみ先行実装 |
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
3. DOM の変更通知（Invalidation）は Phase 3 で接続する前提で、
   `NodeImpl#onMutation` のフックのみ用意している。
4. Selector のうち DOM の querySelector に必要な基本部分を Phase 2 で
   先行実装した。擬似クラス等は Phase 3。

## 実装上の問題点

- HTML Tree Construction は部分実装であり、未対応範囲が残る
  （docs/WPT.md の一覧参照）。WPT の本格取り込みは未実施。
- NodeList は一部スナップショット意味論で、完全な Live ではない。
- Rendering は DisplayList の枠のみで、Layout / Paint は未実装。
- JavaScript は未接続のため、現状の JBK はスクリプトを実行できない。

## 最初に着手すべき作業（次の順序）

1. Phase 3: CSS Parser → Selector 拡張（擬似クラス）→ Cascade →
   Computed Style → Block Layout → Paint → Host Renderer 接続。
2. あわせて DOM 変更通知（onMutation）を Style Invalidation へ接続。
3. Phase 4: GraalJS Adapter（ライセンス確認のうえ依存追加）、
   Realm、DOM Binding、Console。
