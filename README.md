# Java Web Browser

JavaFX の `WebView`（WebKit ベースの描画エンジン）を使った、タブ型のシンプルな Web ブラウザです。
Java だけで「本物の Web ページ（HTML / CSS / JavaScript）」を表示できます。

## 機能

- タブブラウジング（`target="_blank"` のリンクも新しいタブで開く）
- 戻る / 進む / 再読み込み / 停止 / ホーム
- アドレスバー：URL をそのまま開くほか、キーワードを入れると DuckDuckGo で検索
- ページタイトルをタブ名とウィンドウタイトルに反映
- 読み込みプログレスバーとステータス表示
- ブックマーク：追加・メニューからの移動・管理（削除）
  - 保存先は `~/.java-web-browser/bookmarks.tsv`（タイトルと URL の TSV 形式）
- ページ内検索（Ctrl+F）
- ズーム（Ctrl++ / Ctrl+- / Ctrl+0）
- JavaScript の `alert()` 表示、ポップアップハンドリング

## ショートカット

| キー | 動作 |
|---|---|
| Ctrl+T | 新しいタブ |
| Ctrl+W | タブを閉じる |
| Ctrl+L | アドレスバーへ移動 |
| Ctrl+F | ページ内検索 |
| Ctrl+D | ブックマーク追加 |
| Ctrl+R / F5 | 再読み込み |
| Alt+← / Alt+→ | 戻る / 進む |
| Ctrl++ / Ctrl+- / Ctrl+0 | ズーム変更 / リセット |

## 必要なもの

- JDK 17 以上
- Maven 3.8 以上（初回実行時に JavaFX 21 を自動でダウンロードします）

## 実行方法

```bash
cd java-web-browser
mvn javafx:run
```

コンパイルだけ確認する場合:

```bash
mvn compile
```

実行可能 JAR を作る場合（依存関係込みではありません。配布するなら `jpackage` の利用を推奨）:

```bash
mvn package
```

## 構成

```
src/main/java/
├── module-info.java
└── com/example/javabrowser/
    ├── Main.java          … アプリ本体（ウィンドウ、メニュー、ツールバー、ショートカット）
    ├── BrowserTab.java    … 1タブ分の WebView / アドレスバー / 履歴 / ズーム / 検索
    └── BookmarkStore.java … ブックマークの読み書き（TSV ファイルへ永続化）
```

## 既知の制限（WebView 由来）

- ファイルのダウンロードは WebView が標準対応していないため未実装です
  （リンクをクリックしても保存ダイアログは出ません）。
- 動画サイトなど、一部のサイトは WebKit の対応状況により正しく表示できない場合があります。
- Cookie は同一アプリ実行中は保持されますが、ブラウザ並みのプロファイル管理機能はありません。

## 拡張アイデア

- ダウンロード対応：`engine.locationProperty()` やリンクの URL を監視し、
  `HttpURLConnection` で別途保存する
- 履歴画面：開いたページを時系列で一覧表示する
- 設定画面：ホームページと検索エンジンを切り替えられるようにする
- 広告ブロック：`WebEngine` の `setUserAgent` やリクエスト遮断は標準では難しいため、
  プロキシ層を挟む設計が必要
