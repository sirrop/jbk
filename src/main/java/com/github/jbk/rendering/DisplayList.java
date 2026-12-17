package com.github.jbk.rendering;

import java.util.List;

/**
 * レイアウト結果から生成される描画命令の列（仕様書 9.3）。
 *
 * <p>描画命令と Host の具体的な描画実装を分離するための中間層。
 * {@link Renderer} はこの命令列を Host の描画 API へ変換する。</p>
 */
public record DisplayList(List<DrawCommand> commands) {

    public DisplayList {
        commands = commands == null ? List.of() : List.copyOf(commands);
    }

    public static DisplayList empty() {
        return new DisplayList(List.of());
    }

    public boolean isEmpty() {
        return commands.isEmpty();
    }

    /** 描画命令。Phase 3 の Paint が生成する。 */
    public sealed interface DrawCommand {

        /**
         * テキスト描画。x / y はベースラインの開始位置、color は CSS カラー文字列。
         * フォント指定はレイアウト時の計測と一致させるため FontDescriptor を含む。
         */
        record DrawText(String text, double x, double y, double fontSize, String color,
                        String fontFamily, String fontWeight, String fontStyle)
                implements DrawCommand {
        }

        /** 矩形の塗りつぶし。color は CSS カラー文字列。 */
        record FillRect(double x, double y, double width, double height, String color)
                implements DrawCommand {
        }
    }
}
