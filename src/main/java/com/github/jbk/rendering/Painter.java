package com.github.jbk.rendering;

import com.github.jbk.css.layout.LayoutBox;
import com.github.jbk.css.style.ComputedStyle;

import java.util.ArrayList;
import java.util.List;

/**
 * Paint 工程（仕様書 9）。レイアウト結果を描画命令（DisplayList）へ変換する。
 *
 * <p>描画順はツリー順（親の背景・境界 → 子）とする。
 * opacity は DisplayList の命令に含まれていないため Phase 3 では未反映
 * （未対応として明示する）。visibility: hidden のボックスは描画しない。</p>
 */
public final class Painter {

    private Painter() {
    }

    public static DisplayList paint(LayoutBox root) {
        List<DisplayList.DrawCommand> commands = new ArrayList<>();
        if (root != null) {
            paintBox(root, commands);
        }
        return new DisplayList(commands);
    }

    private static void paintBox(LayoutBox box, List<DisplayList.DrawCommand> out) {
        ComputedStyle style = box.getStyle();
        if (style != null && style.get("visibility").equals("hidden")) {
            return;
        }
        if (box.getKind() == LayoutBox.Kind.TEXT_LINE) {
            // ランごとに描画する（ラン単位でスタイルが保持されている）
            for (LayoutBox.TextRun run : box.getRuns()) {
                ComputedStyle runStyle = run.style();
                double fontSize = runStyle != null ? runStyle.fontSizePx() : 16;
                String color = runStyle != null ? runStyle.get("color") : "#000000";
                FontDescriptor font = runStyle != null
                        ? FontDescriptor.from(runStyle)
                        : new FontDescriptor("sans-serif", fontSize, "normal", "normal");
                // y は行ボックスの上端。ベースラインはフォントサイズ分下げる近似
                out.add(new DisplayList.DrawCommand.DrawText(
                        run.text(), run.x(), box.getY() + fontSize, fontSize, color,
                        font.family(), font.weight(), font.style()));
            }
            return;
        }

        if (style != null) {
            String background = style.get("background-color");
            if (background != null && !background.equals("transparent")) {
                out.add(new DisplayList.DrawCommand.FillRect(
                        box.getX(), box.getY(), box.getWidth(), box.getHeight(), background));
            }
            paintBorders(box, style, out);
        }
        for (LayoutBox child : box.getChildren()) {
            paintBox(child, out);
        }
    }

    private static void paintBorders(LayoutBox box, ComputedStyle style,
                                     List<DisplayList.DrawCommand> out) {
        String borderStyle = style.get("border-style");
        if (borderStyle.equals("none") || borderStyle.equals("hidden")) return;
        double containing = box.getWidth();
        double top = style.resolveLengthPxOr("border-top-width", containing, 0);
        double right = style.resolveLengthPxOr("border-right-width", containing, 0);
        double bottom = style.resolveLengthPxOr("border-bottom-width", containing, 0);
        double left = style.resolveLengthPxOr("border-left-width", containing, 0);
        String color = style.get("border-color");
        double x = box.getX();
        double y = box.getY();
        double w = box.getWidth();
        double h = box.getHeight();
        if (top > 0) out.add(new DisplayList.DrawCommand.FillRect(x, y, w, top, color));
        if (bottom > 0) out.add(new DisplayList.DrawCommand.FillRect(x, y + h - bottom, w, bottom, color));
        if (left > 0) out.add(new DisplayList.DrawCommand.FillRect(x, y, left, h, color));
        if (right > 0) out.add(new DisplayList.DrawCommand.FillRect(x + w - right, y, right, h, color));
    }
}
