package com.github.jbk.css.style;

import java.util.Map;

/**
 * 計算済みスタイル（仕様書 7.4: Computed Values）。
 *
 * <p>値は原則として文字列で保持する。font-size は px に解決済み。
 * それ以外の長さ（em / %）はレイアウト時に文脈（フォントサイズ、
 * 包含ブロック幅）で解決する。</p>
 */
public final class ComputedStyle {

    public enum LengthUnit { PX, PERCENT, EM, AUTO, NONE, NUMBER }

    /** パース済みの長さ。AUTO / NONE のとき value は意味を持たない。 */
    public record Length(double value, LengthUnit unit) {
        public boolean isAuto() {
            return unit == LengthUnit.AUTO || unit == LengthUnit.NONE;
        }
    }

    private final Map<String, String> values;

    public ComputedStyle(Map<String, String> values) {
        this.values = Map.copyOf(values);
    }

    /** プロパティの計算済み値。未設定なら初期値を返す。 */
    public String get(String property) {
        String value = values.get(property);
        if (value != null) return value;
        return CssProperties.initialValue(property);
    }

    public boolean has(String property) {
        return values.containsKey(property);
    }

    public String display() {
        return get("display");
    }

    public String position() {
        return get("position");
    }

    /** font-size の px 値（計算時に解決済み）。 */
    public double fontSizePx() {
        Length length = parseLength(get("font-size"));
        return length.unit() == LengthUnit.PX ? length.value() : 16.0;
    }

    /** line-height の px 値。normal は font-size * 1.2 とする（UA 依存の近似）。 */
    public double lineHeightPx() {
        String raw = get("line-height");
        if (raw == null || raw.equals("normal")) return fontSizePx() * 1.2;
        Length length = parseLength(raw);
        return switch (length.unit()) {
            case PX -> length.value();
            case NUMBER, EM -> length.value() * fontSizePx();
            case PERCENT -> length.value() / 100.0 * fontSizePx();
            default -> fontSizePx() * 1.2;
        };
    }

    /**
     * 長さプロパティを px に解決する。auto / none の場合は null。
     *
     * @param percentBase % の基準（包含ブロック幅など）
     */
    public Double resolveLengthPx(String property, double percentBase) {
        Length length = parseLength(get(property));
        return switch (length.unit()) {
            case PX -> length.value();
            case PERCENT -> length.value() / 100.0 * percentBase;
            case EM -> length.value() * fontSizePx();
            case NUMBER -> length.value();
            default -> null;
        };
    }

    /** auto の場合は defaultValue を返す resolveLengthPx。 */
    public double resolveLengthPxOr(String property, double percentBase, double defaultValue) {
        Double resolved = resolveLengthPx(property, percentBase);
        return resolved == null ? defaultValue : resolved;
    }

    public static Length parseLength(String raw) {
        if (raw == null) return new Length(0, LengthUnit.NONE);
        String value = raw.trim().toLowerCase(java.util.Locale.ROOT);
        if (value.equals("auto") || value.equals("none")) return new Length(0, LengthUnit.AUTO);
        try {
            if (value.endsWith("px")) {
                return new Length(Double.parseDouble(value.substring(0, value.length() - 2)), LengthUnit.PX);
            }
            if (value.endsWith("%")) {
                return new Length(Double.parseDouble(value.substring(0, value.length() - 1)), LengthUnit.PERCENT);
            }
            if (value.endsWith("em")) {
                return new Length(Double.parseDouble(value.substring(0, value.length() - 2)), LengthUnit.EM);
            }
            return new Length(Double.parseDouble(value), LengthUnit.NUMBER);
        } catch (NumberFormatException e) {
            return new Length(0, LengthUnit.NONE);
        }
    }

    @Override
    public String toString() {
        return values.toString();
    }
}
