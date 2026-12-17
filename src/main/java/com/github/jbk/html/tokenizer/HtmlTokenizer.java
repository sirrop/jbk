package com.github.jbk.html.tokenizer;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * HTML トークナイザ（仕様書 6.1）。
 *
 * <p>HTML Living Standard の Tokenization を参考にした部分実装。
 * 対応範囲:</p>
 * <ul>
 *   <li>開始タグ / 終了タグ / 属性（引用符付き・なし・真偽値）/ 自己終了タグ</li>
 *   <li>コメント、DOCTYPE、テキスト</li>
 *   <li>文字参照（テキスト・属性値・RCDATA 内）</li>
 *   <li>Raw Text Elements（script, style 等）と RCDATA（title, textarea）</li>
 * </ul>
 *
 * <p>未対応は docs/WPT.md の対応範囲に明記する
 * （例: 一部の bogus comment の細部、PLAINTEXT 等）。</p>
 */
public final class HtmlTokenizer {

    private static final Set<String> RAW_TEXT_ELEMENTS =
            Set.of("script", "style", "iframe", "xmp", "noembed", "noframes");
    private static final Set<String> RCDATA_ELEMENTS = Set.of("title", "textarea");

    private final String input;
    private int pos;

    /** Raw Text / RCDATA の内容など、開始タグの直後に続くトークン。 */
    private final List<Token> pending = new ArrayList<>();

    public HtmlTokenizer(String input) {
        this.input = input == null ? "" : input;
    }

    /** 入力全体をトークン化する。末尾に EndOfFile トークンが付く。 */
    public List<Token> tokenize() {
        List<Token> tokens = new ArrayList<>();
        while (pos < input.length()) {
            char c = input.charAt(pos);
            if (c == '<' && pos + 1 < input.length() && isTagOpen(input.charAt(pos + 1))) {
                Token token = readTagLike();
                if (token != null) tokens.add(token);
                // 開始タグ本体を先に並べ、その後に raw text を続ける
                tokens.addAll(pending);
                pending.clear();
            } else {
                String text = readText();
                if (!text.isEmpty()) {
                    tokens.add(new Token.Characters(CharacterReferences.decode(text)));
                }
            }
        }
        tokens.add(new Token.EndOfFile());
        return tokens;
    }

    private boolean isTagOpen(char c) {
        return Character.isLetter(c) || c == '!' || c == '/' || c == '?';
    }

    /** '<' から始まる構造を読む。raw text は pending に積まれる。 */
    private Token readTagLike() {
        char next = input.charAt(pos + 1);
        if (next == '!') {
            if (input.startsWith("<!--", pos)) return readComment();
            if (input.regionMatches(true, pos, "<!doctype", 0, 9)) return readDoctype();
            return readBogusComment();
        }
        if (next == '?') {
            return readBogusComment();
        }
        if (next == '/') {
            if (pos + 2 < input.length() && Character.isLetter(input.charAt(pos + 2))) {
                return readEndTag();
            }
            return readBogusComment();
        }
        return readStartTag();
    }

    private Token readComment() {
        pos += 4; // "<!--"
        int end = input.indexOf("-->", pos);
        String data;
        if (end < 0) {
            data = input.substring(pos);
            pos = input.length();
        } else {
            data = input.substring(pos, end);
            pos = end + 3;
        }
        return new Token.Comment(data);
    }

    private Token readBogusComment() {
        int end = input.indexOf('>', pos);
        String data;
        if (end < 0) {
            data = input.substring(pos + 1);
            pos = input.length();
        } else {
            data = input.substring(pos + 1, end);
            pos = end + 1;
        }
        return new Token.Comment(data);
    }

    private Token readDoctype() {
        int end = input.indexOf('>', pos);
        String content = end < 0 ? input.substring(pos) : input.substring(pos, end);
        pos = end < 0 ? input.length() : end + 1;
        // "<!DOCTYPE html PUBLIC "..." "...">" の最小解析
        String[] parts = content.replaceAll("[\"']", " ").trim().split("\\s+");
        String name = parts.length > 1 ? parts[1].toLowerCase(Locale.ROOT) : "";
        String publicId = "";
        String systemId = "";
        String upper = content.toUpperCase(Locale.ROOT);
        int pub = upper.indexOf("PUBLIC");
        int sys = upper.indexOf("SYSTEM");
        List<String> quoted = extractQuoted(content);
        if (pub >= 0 && quoted.size() >= 1) publicId = quoted.get(0);
        if (pub >= 0 && quoted.size() >= 2) systemId = quoted.get(1);
        else if (sys >= 0 && quoted.size() >= 1) systemId = quoted.get(0);
        return new Token.Doctype(name, publicId, systemId);
    }

    private List<String> extractQuoted(String text) {
        List<String> result = new ArrayList<>();
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '"' || c == '\'') {
                int end = text.indexOf(c, i + 1);
                if (end < 0) break;
                result.add(text.substring(i + 1, end));
                i = end;
            }
        }
        return result;
    }

    private Token readEndTag() {
        pos += 2; // "</"
        String name = readTagName();
        int end = input.indexOf('>', pos);
        pos = end < 0 ? input.length() : end + 1;
        return new Token.EndTag(name);
    }

    private Token readStartTag() {
        pos++; // "<"
        String name = readTagName();
        Map<String, String> attributes = new LinkedHashMap<>();
        boolean selfClosing = false;

        while (pos < input.length()) {
            skipWhitespace();
            if (pos >= input.length()) break;
            char c = input.charAt(pos);
            if (c == '>') {
                pos++;
                break;
            }
            if (c == '/') {
                if (pos + 1 < input.length() && input.charAt(pos + 1) == '>') {
                    selfClosing = true;
                    pos += 2;
                    break;
                }
                pos++; // 単独の '/' は無視（エラー回復）
                continue;
            }
            String attrName = readAttributeName();
            if (attrName.isEmpty()) {
                pos++;
                continue;
            }
            skipWhitespace();
            String attrValue = "";
            if (pos < input.length() && input.charAt(pos) == '=') {
                pos++;
                skipWhitespace();
                attrValue = readAttributeValue();
            }
            // 重複した属性は最初のものを優先（HTML 標準）
            attributes.putIfAbsent(attrName, CharacterReferences.decode(attrValue));
        }

        Token.StartTag startTag = new Token.StartTag(name, attributes, selfClosing);

        // Raw Text / RCDATA: 対応する終了タグまでをテキストとして読む
        if (!selfClosing && RAW_TEXT_ELEMENTS.contains(name)) {
            String raw = readRawText(name);
            if (!raw.isEmpty()) pending.add(new Token.Characters(raw));
        } else if (!selfClosing && RCDATA_ELEMENTS.contains(name)) {
            String raw = readRawText(name);
            if (!raw.isEmpty()) pending.add(new Token.Characters(CharacterReferences.decode(raw)));
        }
        return startTag;
    }

    private String readRawText(String tagName) {
        String closer = "</" + tagName;
        int end = indexOfIgnoreCase(closer, pos);
        if (end < 0) {
            String raw = input.substring(pos);
            pos = input.length();
            return raw;
        }
        String raw = input.substring(pos, end);
        pos = end; // 終了タグは通常の経路で読む
        return raw;
    }

    private int indexOfIgnoreCase(String needle, int from) {
        for (int i = from; i + needle.length() <= input.length(); i++) {
            if (input.regionMatches(true, i, needle, 0, needle.length())) {
                // タグ名の直後が空白・'/'・'>' の場合のみ終了タグとみなす
                int after = i + needle.length();
                if (after >= input.length() || input.charAt(after) == '>'
                        || input.charAt(after) == '/' || Character.isWhitespace(input.charAt(after))) {
                    return i;
                }
            }
        }
        return -1;
    }

    private String readText() {
        int start = pos;
        while (pos < input.length()) {
            if (input.charAt(pos) == '<' && pos + 1 < input.length()
                    && isTagOpen(input.charAt(pos + 1))) {
                break;
            }
            pos++;
        }
        return input.substring(start, pos);
    }

    private String readTagName() {
        int start = pos;
        while (pos < input.length()) {
            char c = input.charAt(pos);
            if (Character.isWhitespace(c) || c == '/' || c == '>') break;
            pos++;
        }
        return input.substring(start, pos).toLowerCase(Locale.ROOT);
    }

    private String readAttributeName() {
        int start = pos;
        while (pos < input.length()) {
            char c = input.charAt(pos);
            if (Character.isWhitespace(c) || c == '=' || c == '/' || c == '>') break;
            pos++;
        }
        return input.substring(start, pos).toLowerCase(Locale.ROOT);
    }

    private String readAttributeValue() {
        if (pos >= input.length()) return "";
        char c = input.charAt(pos);
        if (c == '"' || c == '\'') {
            pos++;
            int start = pos;
            while (pos < input.length() && input.charAt(pos) != c) pos++;
            String value = input.substring(start, pos);
            if (pos < input.length()) pos++; // 閉じ引用符
            return value;
        }
        int start = pos;
        while (pos < input.length()) {
            char ch = input.charAt(pos);
            if (Character.isWhitespace(ch) || ch == '>') break;
            pos++;
        }
        return input.substring(start, pos);
    }

    private void skipWhitespace() {
        while (pos < input.length() && Character.isWhitespace(input.charAt(pos))) pos++;
    }
}
