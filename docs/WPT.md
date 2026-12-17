# Web Platform Tests（WPT）への対応方針

JBK は開発初期から Web Platform Tests（WPT）を意識して開発する。
ただし最初から全テストの合格は要求しない（仕様書 15.3）。
方針は「対応範囲を明示し、実装済み仕様について適切なテストを実施する」こと。

## 基本方針

1. **一次仕様を正とする**: 実装の判断は WHATWG / W3C / ECMA の一次仕様に基づく。
   WPT はその検証手段であり、独自挙動の根拠にはしない（仕様書ルール 12）。
2. **対応範囲を機械可読に管理する**: `conformance/wpt-manifest.yaml` に
   WPT の対象領域ごとに JBK の対応状況を記録する。ステータスは
   `not-started` / `partial` / `passing-subset` / `passing` の 4 段階。
3. **小さなサブセットから取り込む**: 各 Phase では、対象モジュールに対応する
   WPT 領域から代表ケースを選び、JBK の単体テストとして移植する。
   移植したテストには出典（WPT のパス）をコメントで明記する。
4. **未実装を実装済みにしない**: 対応していないケースは manifest に
   未対応として残し、テストは `@Disabled` 等で理由付きで置くか、
   そもそも合格扱いにしない（仕様書ルール 13 / 14）。
5. **将来の本格導入に備える**: WPT 本体を取り込む段階では、
   テストハーネス（testharness.js 相当の実行方法）ではなく、
   まずデータ駆動型のケース（html5lib-tests 形式など）を対象にする。

## ライセンス

WPT は BSD 3-Clause License で配布されている。テストファイルを
リポジトリへ取り込む場合は、出典とライセンス表記を保持すること
（仕様書ルール 16: 依存・取り込み時はライセンスを確認する）。
現時点では WPT のファイル自体は取り込んでおらず、
観点を参考にした JBK 独自テストのみを置いている。

## モジュールと WPT 領域の対応

| JBK モジュール | WPT 領域 | 現状 |
|---|---|---|
| html/tokenizer, html/parser | `html/syntax/parsing/`、html5lib-tests（tokenizer / tree-construction） | 部分対応。代表ケースを単体テスト化済み |
| dom | `dom/nodes/`、`dom/traversal/`、`dom/collections/` | 部分対応（基本操作と querySelector） |
| css/parser | `css/css-syntax/` | 部分対応（Tokenizer / Parser 分離、エスケープ境界まで。詳細は manifest） |
| css/selector | `css/selectors/` | 基本セレクタのみ部分対応 |
| css/cascade, layout | `css/css-cascade/`、`css/css-flexbox/`、`css/css-grid/` 等 | 部分対応（Cascade と Block Layout の MVP。Flexbox / Grid は Phase 6） |
| javascript / webapi | `html/webappapis/`（timers 等）、Test262 | JavaScript は Phase 4 で部分対応（GraalJS アダプタ、DOM Binding、Console）。timers 等の Web API は未着手（Phase 5） |
| event | `dom/events/`、`uievents/` | 未着手（Phase 5） |
| 全体 | `infrastructure/` | — |

## 現在の主な未対応（HTML / DOM、Phase 2 時点）

- HTML Tree Construction:
  - adoption agency algorithm（書式要素の入れ違いの本格回復）
  - table の foster parenting
  - template 要素の contents モデル
  - plaintext、frameset、foreign content（SVG / MathML の統合点）
  - active formatting elements の再構築
- Tokenizer:
  - 文字参照の完全な名前付きテーブル（現状は主要なもののみ）
  - 一部の bogus comment / EOF in tag 等の細部
- DOM:
  - Live な NodeList / HTMLCollection の完全な意味論（一部はスナップショット）
  - MutationObserver、Custom Elements、Shadow DOM（Phase 5 以降の検討対象）
- Selector:
  - 擬似クラス / 擬似要素（Phase 3）

## テストの書き方（約束）

- 新規実装には対応する単体テストを追加する（仕様書ルール 15）。
- WPT 由来の観点で書いたテストは、クラスまたはメソッドのコメントに
  対応する WPT 領域を書く。
- 仕様と異なる挙動をテストで固定してはならない。差異に気づいたら
  manifest と本書の未対応リストを更新する。
