package com.github.jbk.css.layout;

import com.github.jbk.css.cascade.StyleEngine;
import com.github.jbk.dom.DocumentImpl;
import com.github.jbk.html.parser.HtmlParser;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Block Layout の単体テスト。座標はすべて決定的な入力（800px 幅）で検証する。 */
class LayoutTest {

    private LayoutBox layout(String html, String css, double width) {
        DocumentImpl doc = new HtmlParser().parse(html);
        StyleEngine engine = new StyleEngine();
        if (css != null) engine.addAuthorStylesheet(css);
        return BlockLayout.layout(doc, engine.compute(doc), width, 600);
    }

    private LayoutBox findByTag(LayoutBox box, String tag) {
        if (box.getElement() != null && box.getElement().getTagName().equals(tag)) return box;
        for (LayoutBox child : box.getChildren()) {
            LayoutBox found = findByTag(child, tag);
            if (found != null) return found;
        }
        return null;
    }

    @Test
    void blockStackingWithExplicitHeight() {
        LayoutBox root = layout(
                "<style>div { height: 50px; margin: 0; } body { margin: 0; }</style>"
                        + "<div></div><div></div>", null, 800);
        LayoutBox body = findByTag(root, "BODY");
        assertEquals(2, body.getChildren().size());
        assertEquals(0, body.getChildren().get(0).getY(), 0.001);
        assertEquals(50, body.getChildren().get(1).getY(), 0.001);
        assertEquals(100, body.getContentHeight(), 0.001);
    }

    @Test
    void widthPercentAndPx() {
        LayoutBox root = layout(
                "<style>body { margin: 0; } #a { width: 50%; } #b { width: 200px; }</style>"
                        + "<div id=\"a\"></div><div id=\"b\"></div>", null, 800);
        assertEquals(400, findById(root, "a").getWidth(), 0.001);
        assertEquals(200, findById(root, "b").getWidth(), 0.001);
    }

    private LayoutBox findById(LayoutBox box, String id) {
        if (box.getElement() != null && id.equals(box.getElement().getAttribute("id"))) return box;
        for (LayoutBox child : box.getChildren()) {
            LayoutBox found = findById(child, id);
            if (found != null) return found;
        }
        return null;
    }

    @Test
    void paddingBorderAndBoxSizing() {
        LayoutBox root = layout(
                "<style>body { margin: 0; }"
                        + "#a { width: 100px; padding: 10px; border: 5px solid black; }"
                        + "#b { width: 100px; padding: 10px; border: 5px solid black; box-sizing: border-box; }</style>"
                        + "<div id=\"a\"></div><div id=\"b\"></div>", null, 800);
        // content-box: 100 + 20 + 10 = 130
        assertEquals(130, findById(root, "a").getWidth(), 0.001);
        assertEquals(100, findById(root, "a").getContentWidth(), 0.001);
        // border-box: 全体で 100、内容は 70
        assertEquals(100, findById(root, "b").getWidth(), 0.001);
        assertEquals(70, findById(root, "b").getContentWidth(), 0.001);
    }

    @Test
    void siblingMarginCollapsing() {
        LayoutBox root = layout(
                "<style>body { margin: 0; } div { height: 10px; margin-top: 20px; margin-bottom: 30px; }</style>"
                        + "<div></div><div></div>", null, 800);
        LayoutBox body = findByTag(root, "BODY");
        LayoutBox second = body.getChildren().get(1);
        // 1つ目: y=20, height=10 → 終端 30。間隔は max(30, 20) = 30 → 2つ目の y=60
        assertEquals(60, second.getY(), 0.001);
    }

    @Test
    void textWrappingProducesMultipleLines() {
        // 幅 100px、font-size 16px → 1文字 8px。5文字の単語は 40px、1行に2単語
        LayoutBox root = layout(
                "<style>body { margin: 0; } p { width: 100px; margin: 0; font-size: 16px; line-height: 20px; }</style>"
                        + "<p>aaaaa bbbbb ccccc ddddd</p>", null, 800);
        LayoutBox p = findByTag(root, "P");
        long lines = p.getChildren().stream()
                .filter(b -> b.getKind() == LayoutBox.Kind.TEXT_LINE).count();
        assertEquals(2, lines);
        assertEquals(40, p.getHeight(), 0.001);
    }

    @Test
    void displayNoneRemovesSubtree() {
        LayoutBox root = layout(
                "<style>body { margin: 0; } #hidden { display: none; }</style>"
                        + "<div>shown</div><div id=\"hidden\">hidden</div>", null, 800);
        LayoutBox body = findByTag(root, "BODY");
        assertEquals(1, body.getChildren().size());
    }

    @Test
    void relativePositionShifts() {
        LayoutBox root = layout(
                "<style>body { margin: 0; } #r { position: relative; left: 15px; top: 5px; height: 10px; }</style>"
                        + "<div id=\"r\"></div>", null, 800);
        LayoutBox r = findById(root, "r");
        assertEquals(15, r.getX(), 0.001);
        assertEquals(5, r.getY(), 0.001);
    }

    @Test
    void absolutePositionUsesViewport() {
        LayoutBox root = layout(
                "<style>body { margin: 0; } #a { position: absolute; left: 100px; top: 40px; width: 50px; height: 20px; }</style>"
                        + "<div id=\"a\"></div><p>flow</p>", null, 800);
        LayoutBox a = findById(root, "a");
        assertEquals(100, a.getX(), 0.001);
        assertEquals(40, a.getY(), 0.001);
        // 通常フローの p は絶対配置要素に押し出されない
        LayoutBox p = findByTag(root, "P");
        assertTrue(p.getY() < 40);
    }

    @Test
    void autoMarginsCenterBlock() {
        LayoutBox root = layout(
                "<style>body { margin: 0; } #c { width: 200px; margin-left: auto; margin-right: auto; }</style>"
                        + "<div id=\"c\"></div>", null, 800);
        assertEquals(300, findById(root, "c").getX(), 0.001);
    }
}
