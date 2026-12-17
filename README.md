# Java Browser Kit (JBK)

JVM 上で動作する汎用 Web ランタイムを提供するライブラリです。

HTML / CSS / JavaScript で記述された Web コンテンツを Java アプリケーション上で
実行・描画できる環境を提供します。特定の GUI フレームワークには依存せず、
Host アプリケーションが提供する描画環境（Canvas）と入力イベントを通じて動作します。

JBK は単なる HTML ビューアーやブラウザ UI ではありません。
ブラウザ UI（アドレスバー、タブ、ブックマーク等）は非目標であり、
Web 技術を実行するための独立したランタイムを目指します。

- Package root: `com.github.jbk`
- License: Apache License 2.0（[LICENSE](LICENSE)）
- Platform: JVM（Java 21 以上）
- Status: 基本設計書・実装仕様書 v0.1 に基づく初期実装

## 実装状況

| フェーズ | 内容 | 状況 |
|---|---|---|
| Phase 0 | 基盤設計（パッケージ構成、公開 API、ライフサイクル、テスト環境） | ✅ 完了 |
| Phase 1 | Runtime MVP（Runtime / Page / PageContext / JbkPage / Canvas / Renderer / EventQueue / EventLoop） | ✅ 完了・テストあり |
| Phase 2 | HTML / DOM MVP（Tokenizer、Parser、DOM 実装、基本 Selector） | ✅ 完了（部分対応） |
| Phase 3 | CSS / Rendering MVP | ✅ 完了（部分対応） |
| Phase 4 | JavaScript MVP（GraalJS Adapter） | ✅ 完了（部分対応） |
| Phase 5 | Web API / 拡張（EventTarget、Fetch、Promise 等） | 未着手 |
| Phase 6 | 標準準拠の拡大（Flexbox、Grid、WPT 導入） | 未着手 |

詳細な実装状況は [docs/STATUS.md](docs/STATUS.md)、
Web Platform Tests への対応方針と対応範囲は [docs/WPT.md](docs/WPT.md) と
[conformance/wpt-manifest.yaml](conformance/wpt-manifest.yaml) に明示しています。
未対応の範囲を実装済みとして扱うことはしません。

## 使い方（Host 側）

```java
import com.github.jbk.core.*;
import com.github.jbk.event.Events;
import com.github.jbk.rendering.*;

public class HostApp {
    public static void main(String[] args) throws Exception {
        // Host が描画環境を提供する
        Canvas canvas = new Canvas() {
            public int getWidth()  { return 800; }
            public int getHeight() { return 600; }
            public void invalidate() { /* Host の再描画要求 */ }
        };

        Runtime runtime = new Runtime(RuntimeConfiguration.builder(canvas)
                .eventHandler(event -> System.out.println("event: " + event.type()))
                .build());
        runtime.start();

        // Host へは内部 Page ではなく Facade だけが渡る
        JbkPage page = runtime.createPage();
        page.load("<!DOCTYPE html><html><body><p>Hello JBK</p></body></html>");

        // 入力は Runtime の EventQueue へ投入する（Canvas はキューを持たない）
        runtime.eventQueue().offer(Events.MouseEvent.click(10, 20, 1));

        Thread.sleep(500);
        System.out.println("page state: " + page.getState()); // READY

        runtime.stop(); // TERMINATED（再起動は新しい Runtime で）
    }
}
```

## アーキテクチャ

```
Host Application
    |
    |-- JbkPage (Public Facade)
    +-- Host Renderer / Host Input
            |
            v
       Runtime EventQueue
            |
            v
    JBK Runtime（専用スレッドで自律動作）
      Page / PageContext
      HTML / CSS / DOM / JS / Event / Web APIs（フェーズごとに拡張）
      Rendering Pipeline → DisplayList → Renderer → Canvas
```

モジュール構成は仕様書 10 章のパッケージ構成案に従います。

```
com.github.jbk
├── core        Runtime, RuntimeConfiguration, RuntimeState, Page(内部),
│               PageContext, PageState, JbkPage
├── dom         Node, Document, Element, Attr, Text, Comment, NodeList（API 確定・実装は Phase 2）
├── html        HTML Engine（Phase 2）
├── css         CSS Engine（Phase 3）
├── javascript  JavaScriptEngine, JavaScriptEngineFactory（SPI。本体は抽象化のみ、アダプタは別モジュール）
├── event       Event, EventQueue, EventHandler, Events
├── rendering   Canvas, Renderer, DisplayList
├── scheduler   Scheduler, RuntimeScheduler
├── webapi      Web APIs（Phase 5 以降）
├── host        Host Integration 補助
└── utils       汎用ユーティリティ
```

### 設計上の制約（仕様書より）

- Runtime は Host の UI クラスを直接参照しない。自身のイベントループを管理する。
- Runtime 内部のサービス（Scheduler 等）を Host に直接公開しない。
- Page 本体や PageContext を Host へ公開しない。公開は `JbkPage` Facade のみ。
- DOM 操作・JavaScript 実行・イベント処理は Runtime スレッド上で行う。
- TERMINATED / FAILED から RUNNING への遷移は禁止。再起動は新しい Runtime で。
- JavaScript は独自実装せず、GraalJS 等を `JavaScriptEngine` 抽象の背後に置く。
- JavaScript から JVM の任意クラスへアクセスできる設計にしない（最小権限）。

## ビルドとテスト

ビルドツールは Gradle を使います。

```bash
gradle test
gradle build
```

Gradle Wrapper は同梱していないため、初回は手元の Gradle で
`gradle wrapper` を実行して Wrapper を生成してください。

## ロードマップ

仕様書 14 章のフェーズ順に進めます。

1. **Phase 3**: ✅ 完了（部分対応）CSS Parser / Cascade / Computed Style、
   Block Layout、Paint、Host Renderer による描画。
2. **Phase 4**: ✅ 完了（部分対応）GraalJS Adapter（別モジュール
   `javascript-graaljs`）、Realm、DOM Binding、Console。
   `document.createElement("div")` 等のサンプルが動作する。
3. **Phase 5 / 6**: EventTarget・Fetch・Promise 等の Web API 拡張と、
   Flexbox / Grid・WPT 導入による標準準拠の拡大。
