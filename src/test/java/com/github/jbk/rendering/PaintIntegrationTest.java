package com.github.jbk.rendering;

import com.github.jbk.css.cascade.StyleEngine;
import com.github.jbk.css.layout.BlockLayout;
import com.github.jbk.css.layout.LayoutBox;
import com.github.jbk.dom.DocumentImpl;
import com.github.jbk.html.parser.HtmlParser;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Integration Test（仕様書 15.2）:
 * HTML 解析 → CSS 計算 → レイアウト → Paint → DisplayList。
 * Phase 3 の受け入れ条件「文字・背景・基本的なブロック要素を描画できる」を検証する。
 */
class PaintIntegrationTest {

    @Test
    void htmlAndCssProduceDisplayList() {
        DocumentImpl doc = new HtmlParser().parse("""
                <style>
                  body { margin: 0; }
                  #box { background: #336699; width: 200px; height: 80px; }
                  p { color: white; font-size: 20px; }
                </style>
                <div id="box"><p>Hello JBK</p></div>
                """);
        StyleEngine.StyleResult styles = new StyleEngine().compute(doc);
        LayoutBox layout = BlockLayout.layout(doc, styles, 800, 600);
        DisplayList displayList = Painter.paint(layout);

        List<DisplayList.DrawCommand> commands = displayList.commands();
        assertTrue(commands.stream().anyMatch(c ->
                c instanceof DisplayList.DrawCommand.FillRect fill
                        && fill.color().equals("#336699")
                        && fill.width() == 200 && fill.height() == 80),
                "背景の FillRect が含まれること: " + commands);
        assertTrue(commands.stream().anyMatch(c ->
                c instanceof DisplayList.DrawCommand.DrawText text
                        && text.text().equals("Hello JBK")
                        && text.color().equals("white")
                        && text.fontSize() == 20),
                "テキストの DrawText が含まれること: " + commands);
    }
}
