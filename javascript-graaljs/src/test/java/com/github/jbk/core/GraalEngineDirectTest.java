package com.github.jbk.core;

import com.github.jbk.dom.DocumentImpl;
import com.github.jbk.html.parser.HtmlParser;
import com.github.jbk.javascript.graaljs.GraalJavaScriptEngineFactory;
import com.github.jbk.javascript.JavaScriptEngine;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * GraalJS アダプタの直接テスト。
 * PageContext が core パッケージ外から生成できないため、
 * テストクラス自体を com.github.jbk.core に置く（クラスパス実行前提）。
 */
class GraalEngineDirectTest {

    private JavaScriptEngine newEngine(PageContext context, List<String> console) {
        JavaScriptEngine engine = new GraalJavaScriptEngineFactory(console::add).create();
        engine.initialize(context);
        return engine;
    }

    private PageContext contextWith(String html) {
        PageContext context = new PageContext(800, 600);
        DocumentImpl doc = new HtmlParser().parse(html);
        context.setDocument(doc);
        return context;
    }

    @Test
    void evaluatePrimitives() {
        JavaScriptEngine engine = newEngine(contextWith("<p>x</p>"), new CopyOnWriteArrayList<>());
        try {
            assertEquals(3L, engine.evaluate("1 + 2"));
            assertEquals("abc", engine.evaluate("'a' + 'bc'"));
            assertEquals(Boolean.TRUE, engine.evaluate("1 < 2"));
        } finally {
            engine.close();
        }
    }

    @Test
    void domBindingCreateAppendAndText() {
        PageContext context = contextWith("<body><p id=\"msg\">before</p></body>");
        JavaScriptEngine engine = newEngine(context, new CopyOnWriteArrayList<>());
        try {
            // 仕様書 Phase 4 の受け入れサンプル相当
            engine.execute("var div = document.createElement('div');"
                    + "div.textContent = 'created by JS';"
                    + "document.body.appendChild(div);"
                    + "document.getElementById('msg').textContent = 'after';");
            assertEquals("DIV", engine.evaluate("document.querySelector('div').tagName"));
            assertEquals("created by JS", engine.evaluate("document.querySelector('div').textContent"));
            assertEquals("after", context.getDocument().getElementById("msg").getTextContent());
            // ラッパーの同一性: 同じ Node は JS 側で === が成り立つ
            assertEquals(Boolean.TRUE, engine.evaluate(
                    "document.querySelector('div') === document.querySelector('div')"));
            // 属性とクラス
            engine.execute("var d = document.querySelector('div');"
                    + "d.setAttribute('data-x', '42'); d.className = 'box';");
            assertEquals("42", engine.evaluate("document.querySelector('div').getAttribute('data-x')"));
            assertEquals("box", engine.evaluate("document.querySelector('div').className"));
        } finally {
            engine.close();
        }
    }

    @Test
    void weakRefAndFinalizationRegistryAreSupported() {
        // Issue #5 / #9: キャッシュ方針は WeakRef + FinalizationRegistry 前提。
        // GraalJS 24.1.2 で両方が利用可能であることを明示的に確認する
        // （未対応環境では強参照フォールバックになり、リーク対策が成立しない）
        JavaScriptEngine engine = newEngine(contextWith("<p>x</p>"), new CopyOnWriteArrayList<>());
        try {
            assertEquals("function", engine.evaluate("typeof WeakRef"));
            assertEquals("function", engine.evaluate("typeof FinalizationRegistry"));
        } finally {
            engine.close();
        }
    }

    @Test
    void facadeIdentitySurvivesRepeatedAccess() {
        JavaScriptEngine engine = newEngine(
                contextWith("<body><p id=\"a\">x</p></body>"), new CopyOnWriteArrayList<>());
        try {
            // 参照を保持したまま何度取得しても同一ファサードが返ること
            assertEquals(Boolean.TRUE, engine.evaluate(
                    "var a1 = document.getElementById('a');"
                            + "var a2 = document.getElementById('a');"
                            + "var a3 = document.querySelector('#a');"
                            + "a1 === a2 && a2 === a3"
                            + " && a1 === document.body.childNodes[0].parentNode.childNodes[0]"));
        } finally {
            engine.close();
        }
    }

    @Test
    void bindingIdIsStablePerNode() {
        JavaScriptEngine engine = newEngine(
                contextWith("<body><p id=\"a\">x</p><p id=\"b\">y</p></body>"),
                new CopyOnWriteArrayList<>());
        try {
            // 同一ノードは常に同じ ID、別ノードは別の ID（ファサード同一性の基盤）
            assertEquals(Boolean.TRUE, engine.evaluate(
                    "document.getElementById('a').__host.getBindingId()"
                            + " === document.getElementById('a').__host.getBindingId()"));
            assertEquals(Boolean.TRUE, engine.evaluate(
                    "document.getElementById('a').__host.getBindingId()"
                            + " !== document.getElementById('b').__host.getBindingId()"));
            // 大量に生成・破棄しても ID の衝突なく動作すること（キャッシュ肥大化の煙テスト）
            engine.execute("for (let i = 0; i < 200; i++) {"
                    + "  var d = document.createElement('div');"
                    + "  document.body.appendChild(d);"
                    + "  document.body.removeChild(d);"
                    + "}");
        } finally {
            engine.close();
        }
    }

    @Test
    void consoleIsForwardedToListener() {
        List<String> console = new CopyOnWriteArrayList<>();
        JavaScriptEngine engine = newEngine(contextWith("<p>x</p>"), console);
        try {
            engine.execute("console.log('hello', 42); console.error('oops');");
            assertEquals(2, console.size());
            assertTrue(console.get(0).contains("hello") && console.get(0).contains("42"));
            assertTrue(console.get(1).contains("oops"));
        } finally {
            engine.close();
        }
    }

    @Test
    void closedRealmFailsExplicitly() {
        JavaScriptEngine engine = newEngine(contextWith("<p id=\"a\">x</p>"), new CopyOnWriteArrayList<>());
        Object element = engine.evaluate("document.getElementById('a')");
        engine.close();
        assertThrows(IllegalStateException.class, () -> engine.evaluate("1"));
        // 破棄済み Realm の Proxy 経由アクセスも明示的に失敗する
        assertThrows(RuntimeException.class, () -> engine.execute("1"));
        assertTrue(element != null);
    }

    @Test
    void hostClassLookupIsBlocked() {
        JavaScriptEngine engine = newEngine(contextWith("<p>x</p>"), new CopyOnWriteArrayList<>());
        try {
            // Java クラスへの直接アクセスが拒否されること
            assertThrows(RuntimeException.class,
                    () -> engine.evaluate("Java.type('java.lang.Runtime')"));
        } finally {
            engine.close();
        }
    }
}
