package com.github.jbk.rendering;

/**
 * テキスト幅の計測（仕様書 9 の Host 連携点）。
 *
 * <p>レイアウトエンジンはフォントメトリクスをこの抽象に依存し、
 * 具体的なフォント環境には依存しない。Host は自身の描画環境
 * （JavaFX、Swing、独自 Renderer 等）のフォント計測で実装し、
 * RuntimeConfiguration 経由で渡す。レイアウトと描画は
 * 同じ TextMeasurer の基準を共有しなければならない。</p>
 */
public interface TextMeasurer {

    /** 指定フォントでのテキスト幅（px）を返す。 */
    double measureText(String text, FontDescriptor font);

    /**
     * 既定の近似実装。ASCII は 0.5em、その他は 1.0em とする
     * MVP 用の近似であり、実際のフォントメトリクスではない。
     * 表示品質が必要な場合は Host が実フォントで計測する実装を渡すこと。
     */
    TextMeasurer APPROXIMATE = (text, font) -> {
        double width = 0;
        double size = font.sizePx();
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            width += (c < 0x80 ? 0.5 : 1.0) * size;
        }
        return font.isBold() ? width * 1.05 : width;
    };
}
