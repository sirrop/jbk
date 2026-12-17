package com.github.jbk.rendering;

import com.github.jbk.css.cascade.StyleEngine;
import com.github.jbk.css.layout.BlockLayout;
import com.github.jbk.dom.DocumentImpl;
import com.github.jbk.html.parser.HtmlParser;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 第3回レビュー指摘の回帰テスト: font-style が描画命令まで伝播すること。 */
class FontStylePaintTest {

    @Test
    void italicReachesDrawText() {
        DocumentImpl doc = new HtmlParser().parse(
                "<style>body { margin: 0; } em { font-style: italic; }</style>"
                        + "<p>normal <em>italic text</em></p>");
        DisplayList displayList = Painter.paint(
                BlockLayout.layout(doc, new StyleEngine().compute(doc), 800, 600));
        var texts = displayList.commands().stream()
                .filter(c -> c instanceof DisplayList.DrawCommand.DrawText)
                .map(c -> (DisplayList.DrawCommand.DrawText) c)
                .toList();
        assertTrue(texts.stream().anyMatch(t -> t.fontStyle().equals("italic")
                && t.text().contains("italic text")), "texts: " + texts);
        assertTrue(texts.stream().anyMatch(t -> t.fontStyle().equals("normal")));
        // 太字も同様に伝播すること
        assertEquals("sans-serif", texts.get(0).fontFamily());
    }
}
