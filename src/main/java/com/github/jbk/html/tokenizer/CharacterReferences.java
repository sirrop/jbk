package com.github.jbk.html.tokenizer;

import java.util.Map;

/**
 * 文字参照（Character References）のデコード（仕様書 6.1）。
 *
 * <p>対応範囲: 主要な名前付き参照と、10進 / 16進の数値文字参照。
 * 未知の名前付き参照はそのまま残す（エラーにしない）。
 * 名前付き参照の完全な表は HTML Living Standard を参照し、段階的に拡張する。</p>
 */
final class CharacterReferences {

    private static final Map<String, String> NAMED = Map.ofEntries(
            Map.entry("amp", "&"), Map.entry("lt", "<"), Map.entry("gt", ">"),
            Map.entry("quot", "\""), Map.entry("apos", "'"), Map.entry("nbsp", "\u00A0"),
            Map.entry("copy", "©"), Map.entry("reg", "®"), Map.entry("trade", "™"),
            Map.entry("hellip", "…"), Map.entry("mdash", "—"), Map.entry("ndash", "–"),
            Map.entry("laquo", "«"), Map.entry("raquo", "»"), Map.entry("times", "×"),
            Map.entry("divide", "÷"), Map.entry("plusmn", "±"), Map.entry("deg", "°"),
            Map.entry("yen", "¥"), Map.entry("pound", "£"), Map.entry("cent", "¢"),
            Map.entry("euro", "€"), Map.entry("sect", "§"), Map.entry("para", "¶"),
            Map.entry("middot", "·"), Map.entry("bull", "•"), Map.entry("dagger", "†"),
            Map.entry("permil", "‰"), Map.entry("prime", "′"), Map.entry("Prime", "″"),
            Map.entry("larr", "←"), Map.entry("uarr", "↑"), Map.entry("rarr", "→"),
            Map.entry("darr", "↓"), Map.entry("harr", "↔"), Map.entry("infin", "∞"),
            Map.entry("ne", "≠"), Map.entry("le", "≤"), Map.entry("ge", "≥"),
            Map.entry("alpha", "α"), Map.entry("beta", "β"), Map.entry("pi", "π"),
            Map.entry("Sigma", "Σ"), Map.entry("Omega", "Ω")
    );

    private CharacterReferences() {
    }

    static String decode(String text) {
        if (text == null || !text.contains("&")) return text;
        StringBuilder out = new StringBuilder(text.length());
        int i = 0;
        while (i < text.length()) {
            char c = text.charAt(i);
            if (c != '&') {
                out.append(c);
                i++;
                continue;
            }
            int semi = text.indexOf(';', i + 1);
            if (semi < 0 || semi - i > 12) {
                out.append(c);
                i++;
                continue;
            }
            String body = text.substring(i + 1, semi);
            String replacement = resolve(body);
            if (replacement == null) {
                out.append(c);
                i++;
            } else {
                out.append(replacement);
                i = semi + 1;
            }
        }
        return out.toString();
    }

    private static String resolve(String body) {
        if (body.startsWith("#x") || body.startsWith("#X")) {
            return parseCodePoint(body.substring(2), 16);
        }
        if (body.startsWith("#")) {
            return parseCodePoint(body.substring(1), 10);
        }
        return NAMED.get(body);
    }

    private static String parseCodePoint(String digits, int radix) {
        try {
            int cp = Integer.parseInt(digits, radix);
            if (cp <= 0 || cp > 0x10FFFF || (cp >= 0xD800 && cp <= 0xDFFF)) {
                return "�";
            }
            return new String(Character.toChars(cp));
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}
