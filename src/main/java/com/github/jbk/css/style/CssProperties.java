package com.github.jbk.css.style;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * プロパティの初期値・継承の定義と、ショートハンド展開（仕様書 7.4 / 7.5）。
 *
 * <p>初期対応プロパティは仕様書 7.5 の一覧を基本とし、
 * レイアウトに必要な関連プロパティ（background-color、border-* の各辺等）を加える。</p>
 */
public final class CssProperties {

    private CssProperties() {
    }

    private static final Map<String, String> INITIAL_VALUES = Map.ofEntries(
            Map.entry("display", "inline"),
            Map.entry("position", "static"),
            Map.entry("width", "auto"),
            Map.entry("height", "auto"),
            Map.entry("min-width", "auto"),
            Map.entry("max-width", "none"),
            Map.entry("min-height", "auto"),
            Map.entry("max-height", "none"),
            Map.entry("margin-top", "0"),
            Map.entry("margin-right", "0"),
            Map.entry("margin-bottom", "0"),
            Map.entry("margin-left", "0"),
            Map.entry("padding-top", "0"),
            Map.entry("padding-right", "0"),
            Map.entry("padding-bottom", "0"),
            Map.entry("padding-left", "0"),
            Map.entry("border-top-width", "0"),
            Map.entry("border-right-width", "0"),
            Map.entry("border-bottom-width", "0"),
            Map.entry("border-left-width", "0"),
            Map.entry("border-style", "none"),
            Map.entry("border-color", "#000000"),
            Map.entry("background-color", "transparent"),
            Map.entry("color", "#000000"),
            Map.entry("font-family", "sans-serif"),
            Map.entry("font-size", "16px"),
            Map.entry("font-weight", "normal"),
            Map.entry("font-style", "normal"),
            Map.entry("line-height", "normal"),
            Map.entry("text-align", "left"),
            Map.entry("vertical-align", "baseline"),
            Map.entry("overflow", "visible"),
            Map.entry("visibility", "visible"),
            Map.entry("opacity", "1"),
            Map.entry("box-sizing", "content-box"),
            Map.entry("white-space", "normal"),
            Map.entry("top", "auto"),
            Map.entry("right", "auto"),
            Map.entry("bottom", "auto"),
            Map.entry("left", "auto")
    );

    private static final Set<String> INHERITED = Set.of(
            "color", "font-family", "font-size", "font-weight", "font-style",
            "line-height", "text-align", "visibility", "white-space"
    );

    public static String initialValue(String property) {
        return INITIAL_VALUES.getOrDefault(property, "");
    }

    public static boolean isInherited(String property) {
        return INHERITED.contains(property);
    }

    public static Set<String> knownProperties() {
        return INITIAL_VALUES.keySet();
    }

    // ---------------------------------------------------------------
    // ショートハンド展開
    // ---------------------------------------------------------------

    /**
     * 宣言をロングハンドへ展開する。
     * 対応: margin / padding / border-width / border（幅・スタイル・色の抽出）/
     * background（色の抽出）。未対応のショートハンドはそのまま返す。
     */
    public static List<CssDeclaration> expand(CssDeclaration declaration) {
        String property = declaration.property();
        String value = declaration.value();
        boolean important = declaration.important();
        return switch (property) {
            case "margin", "padding", "border-width" -> {
                String prefix = property.equals("border-width") ? "border-" : property + "-";
                String suffix = property.equals("border-width") ? "-width" : "";
                List<String> parts = splitValues(value);
                if (parts.size() < 1 || parts.size() > 4) yield List.of(declaration);
                String top = parts.get(0);
                String right = parts.size() > 1 ? parts.get(1) : top;
                String bottom = parts.size() > 2 ? parts.get(2) : top;
                String left = parts.size() > 3 ? parts.get(3) : right;
                yield List.of(
                        new CssDeclaration(prefix + "top" + suffix, top, important),
                        new CssDeclaration(prefix + "right" + suffix, right, important),
                        new CssDeclaration(prefix + "bottom" + suffix, bottom, important),
                        new CssDeclaration(prefix + "left" + suffix, left, important));
            }
            case "border" -> {
                List<CssDeclaration> out = new ArrayList<>();
                for (String token : splitValues(value)) {
                    if (isLengthToken(token) || token.equals("thin") || token.equals("medium")
                            || token.equals("thick")) {
                        String width = switch (token) {
                            case "thin" -> "1px";
                            case "medium" -> "3px";
                            case "thick" -> "5px";
                            default -> token;
                        };
                        for (String side : List.of("top", "right", "bottom", "left")) {
                            out.add(new CssDeclaration("border-" + side + "-width", width, important));
                        }
                    } else if (isBorderStyle(token)) {
                        out.add(new CssDeclaration("border-style", token, important));
                    } else if (isColorToken(token)) {
                        out.add(new CssDeclaration("border-color", token, important));
                    }
                }
                yield out.isEmpty() ? List.of(declaration) : out;
            }
            case "background" -> {
                for (String token : splitValues(value)) {
                    if (isColorToken(token)) {
                        yield List.of(new CssDeclaration("background-color", token, important));
                    }
                }
                yield List.of();
            }
            default -> List.of(declaration);
        };
    }

    /** 空白区切りの値リスト（括弧内は分割しない）。 */
    public static List<String> splitValues(String value) {
        List<String> parts = new ArrayList<>();
        int depth = 0;
        int start = -1;
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c == '(') depth++;
            else if (c == ')') depth--;
            if (Character.isWhitespace(c) && depth == 0) {
                if (start >= 0) parts.add(value.substring(start, i));
                start = -1;
            } else if (start < 0) {
                start = i;
            }
        }
        if (start >= 0) parts.add(value.substring(start));
        return parts;
    }

    private static boolean isLengthToken(String token) {
        return token.matches("[0-9.]+(px|em|rem|%|pt)?");
    }

    private static boolean isBorderStyle(String token) {
        return Set.of("none", "solid", "dashed", "dotted", "double",
                "groove", "ridge", "inset", "outset", "hidden").contains(token);
    }

    public static boolean isColorToken(String token) {
        String t = token.toLowerCase(java.util.Locale.ROOT);
        return t.startsWith("#") || t.startsWith("rgb(") || t.startsWith("rgba(")
                || t.equals("transparent") || NAMED_COLORS.contains(t);
    }

    private static final Set<String> NAMED_COLORS = Set.of(
            "black", "white", "red", "green", "blue", "yellow", "orange", "purple",
            "pink", "brown", "gray", "grey", "silver", "maroon", "olive", "lime",
            "aqua", "teal", "navy", "fuchsia", "cyan", "magenta", "gold", "beige",
            "ivory", "coral", "salmon", "khaki", "lavender", "turquoise", "violet",
            "indigo", "crimson", "skyblue", "lightgreen", "lightblue", "darkgreen",
            "darkblue", "darkred", "lightgray", "lightgrey", "darkgray", "darkgrey");
}
