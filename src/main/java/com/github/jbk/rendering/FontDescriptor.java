package com.github.jbk.rendering;

/**
 * フォントの指定（テキスト計測と描画で共有する）。
 *
 * <p>レイアウトと描画で異なるフォントメトリクスを使うと表示が崩れるため、
 * 計測は {@link TextMeasurer}、描画命令はこの記述子を通じて
 * 同じフォント指定を参照する。</p>
 *
 * @param family フォントファミリ名（font-family の先頭）
 * @param sizePx フォントサイズ（px）
 * @param weight font-weight の値（normal / bold / 100-900 等）
 * @param style  font-style の値（normal / italic 等）
 */
public record FontDescriptor(String family, double sizePx, String weight, String style) {

    public static FontDescriptor from(com.github.jbk.css.style.ComputedStyle style) {
        String family = style.get("font-family");
        int comma = family.indexOf(',');
        if (comma >= 0) family = family.substring(0, comma);
        family = family.trim().replace("\"", "").replace("'", "");
        if (family.isEmpty()) family = "sans-serif";
        return new FontDescriptor(family, style.fontSizePx(),
                style.get("font-weight"), style.get("font-style"));
    }

    public boolean isBold() {
        return weight.equals("bold") || weight.equals("700") || weight.equals("800")
                || weight.equals("900") || weight.equals("bolder");
    }
}
