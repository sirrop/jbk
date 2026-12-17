package com.github.jbk.css.cascade;

import com.github.jbk.css.style.ComputedStyle;
import com.github.jbk.dom.DocumentImpl;
import com.github.jbk.dom.Element;
import com.github.jbk.html.parser.HtmlParser;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Cascade / Computed Style の単体テスト（WPT css/css-cascade の観点を参考）。 */
class CascadeTest {

    private ComputedStyle styleOf(String html, String css, String selector) {
        DocumentImpl doc = new HtmlParser().parse(html);
        StyleEngine engine = new StyleEngine();
        if (css != null) engine.addAuthorStylesheet(css);
        StyleEngine.StyleResult result = engine.compute(doc);
        Element element = doc.querySelector(selector);
        return result.get(element);
    }

    @Test
    void specificityIdBeatsClassBeatsType() {
        String html = "<p id=\"x\" class=\"a\">t</p>";
        assertEquals("blue", styleOf(html,
                "p { color: red; } .a { color: green; } #x { color: blue; }", "p").get("color"));
        assertEquals("green", styleOf(html,
                "p { color: red; } .a { color: green; }", "p").get("color"));
        assertEquals("red", styleOf(html, "p { color: red; }", "p").get("color"));
    }

    @Test
    void sourceOrderBreaksTies() {
        assertEquals("blue", styleOf("<p>t</p>",
                "p { color: red; } p { color: blue; }", "p").get("color"));
    }

    @Test
    void inlineStyleBeatsAuthorRule() {
        assertEquals("purple", styleOf("<p style=\"color: purple\">t</p>",
                "p { color: red; }", "p").get("color"));
    }

    @Test
    void importantBeatsInlineNormal() {
        assertEquals("red", styleOf("<p style=\"color: purple\">t</p>",
                "p { color: red !important; }", "p").get("color"));
    }

    @Test
    void inheritedAndNonInheritedProperties() {
        DocumentImpl doc = new HtmlParser().parse("<div><p>t</p></div>");
        StyleEngine.StyleResult result = new StyleEngine()
                .addAuthorStylesheet("div { color: teal; margin-left: 30px; }")
                .compute(doc);
        ComputedStyle p = result.get(doc.querySelector("p"));
        assertEquals("teal", p.get("color"));          // 継承する
        assertEquals("0", p.get("margin-left"));        // 継承しない（初期値）
    }

    @Test
    void initialAndInheritKeywords() {
        DocumentImpl doc = new HtmlParser().parse("<div><p>t</p></div>");
        StyleEngine.StyleResult result = new StyleEngine()
                .addAuthorStylesheet("div { color: teal; } p { color: initial; margin-left: inherit; }")
                .compute(doc);
        ComputedStyle div = result.get(doc.querySelector("div"));
        ComputedStyle p = result.get(doc.querySelector("p"));
        assertEquals("#000000", p.get("color"));
        assertEquals(div.get("margin-left"), p.get("margin-left"));
    }

    @Test
    void fontSizeEmResolvesAgainstParent() {
        DocumentImpl doc = new HtmlParser().parse("<div><h1>t</h1></div>");
        StyleEngine.StyleResult result = new StyleEngine()
                .addAuthorStylesheet("div { font-size: 10px; }")
                .compute(doc);
        // h1 は UA シートで 2em → 親 (div) の 10px 基準で 20px
        assertEquals(20.0, result.get(doc.querySelector("h1")).fontSizePx(), 0.001);
        assertEquals(10.0, result.get(doc.querySelector("div")).fontSizePx(), 0.001);
    }

    @Test
    void styleElementIsCollected() {
        DocumentImpl doc = new HtmlParser().parse(
                "<style>p { color: orange; }</style><p>t</p>");
        StyleEngine.StyleResult result = new StyleEngine().compute(doc);
        assertEquals("orange", result.get(doc.querySelector("p")).get("color"));
    }

    @Test
    void uaStylesheetDefaults() {
        DocumentImpl doc = new HtmlParser().parse("<div>t</div><span>s</span><script>1</script>");
        StyleEngine.StyleResult result = new StyleEngine().compute(doc);
        assertEquals("block", result.get(doc.querySelector("div")).display());
        assertEquals("inline", result.get(doc.querySelector("span")).display());
        assertEquals("none", result.get(doc.querySelector("script")).display());
    }

    @Test
    void shorthandExpansion() {
        ComputedStyle style = styleOf("<p>t</p>", "p { margin: 1px 2px 3px; }", "p");
        assertEquals("1px", style.get("margin-top"));
        assertEquals("2px", style.get("margin-right"));
        assertEquals("3px", style.get("margin-bottom"));
        assertEquals("2px", style.get("margin-left"));
    }

    @Test
    void pseudoClassesParticipateInCascade() {
        DocumentImpl doc = new HtmlParser().parse("<ul><li>1</li><li>2</li></ul>");
        StyleEngine.StyleResult result = new StyleEngine()
                .addAuthorStylesheet("li:first-child { color: red; }")
                .compute(doc);
        var items = doc.querySelectorAll("li");
        assertEquals("red", result.get(items.get(0)).get("color"));
        assertEquals("#000000", result.get(items.get(1)).get("color"));
    }
}
