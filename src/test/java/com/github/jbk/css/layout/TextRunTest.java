package com.github.jbk.css.layout;

import com.github.jbk.css.cascade.StyleEngine;
import com.github.jbk.dom.DocumentImpl;
import com.github.jbk.html.parser.HtmlParser;
import com.github.jbk.rendering.DisplayList;
import com.github.jbk.rendering.Painter;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 第2回レビュー指摘の回帰テスト:
 * インライン要素のスタイルがラン単位で保持されること、
 * TextMeasurer の差し替えが折り返しに反映されること。
 */
class TextRunTest {

    private LayoutBox layout(String html) {
        DocumentImpl doc = new HtmlParser().parse(html);
        return BlockLayout.layout(doc, new StyleEngine().compute(doc), 800, 600);
    }

    private LayoutBox findLine(LayoutBox box) {
        if (box.getKind() == LayoutBox.Kind.TEXT_LINE) return box;
        for (LayoutBox child : box.getChildren()) {
            LayoutBox found = findLine(child);
            if (found != null) return found;
        }
        return null;
    }

    @Test
    void mixedInlineStylesBecomeSeparateRuns() {
        LayoutBox root = layout("<style>body { margin: 0; } .red { color: red; }</style>"
                + "<p>Hello <span class=\"red\">World</span> again</p>");
        LayoutBox line = findLine(root);
        List<LayoutBox.TextRun> runs = line.getRuns();
        assertEquals(3, runs.size());
        assertEquals("Hello", runs.get(0).text());
        assertEquals(" World", runs.get(1).text());
        assertEquals("red", runs.get(1).style().get("color"));
        assertEquals(" again", runs.get(2).text());
        assertTrue(runs.get(1).x() > runs.get(0).x());
    }

    @Test
    void painterEmitsPerRunDrawTextWithOwnColor() {
        LayoutBox root = layout("<style>body { margin: 0; } .red { color: red; }</style>"
                + "<p>Hello <span class=\"red\">World</span></p>");
        DisplayList displayList = Painter.paint(root);
        List<DisplayList.DrawCommand.DrawText> texts = displayList.commands().stream()
                .filter(c -> c instanceof DisplayList.DrawCommand.DrawText)
                .map(c -> (DisplayList.DrawCommand.DrawText) c)
                .toList();
        assertEquals(2, texts.size());
        assertEquals("#000000", texts.get(0).color());
        assertEquals("red", texts.get(1).color());
        assertEquals(" World", texts.get(1).text());
    }

    @Test
    void customTextMeasurerChangesWrapping() {
        String html = "<style>body { margin: 0; } p { width: 100px; margin: 0; }</style>"
                + "<p>aaaaa bbbbb ccccc ddddd</p>";
        DocumentImpl doc = new HtmlParser().parse(html);
        StyleEngine.StyleResult styles = new StyleEngine().compute(doc);
        // 1文字 1px の計測では全単語が 1 行に収まる
        LayoutBox root = BlockLayout.layout(doc, styles, 800, 600,
                (text, font) -> text.length() * 1.0);
        LayoutBox p = findByTag(root, "P");
        long lines = p.getChildren().stream()
                .filter(b -> b.getKind() == LayoutBox.Kind.TEXT_LINE).count();
        assertEquals(1, lines);
    }

    private LayoutBox findByTag(LayoutBox box, String tag) {
        if (box.getElement() != null && box.getElement().getTagName().equals(tag)) return box;
        for (LayoutBox child : box.getChildren()) {
            LayoutBox found = findByTag(child, tag);
            if (found != null) return found;
        }
        return null;
    }
}
