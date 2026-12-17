package com.github.jbk.css.tokenizer;

import java.util.ArrayList;
import java.util.List;

/**
 * CSS トークナイザー（CSS Syntax Module Level 3 の部分実装）。
 *
 * <p>Parser と責務を分離する: ここでは字句解析だけを行い、
 * 文字列・コメント・エスケープを正しく原子化する。
 * これにより、文字列中の波括弧等が構文解析を壊さない。</p>
 *
 * <p>未対応: url() の細部（引用符なし URL は単一トークンとして扱う）、
 * エスケープのデコード（トークンの text は原文のまま保持する）。</p>
 */
public final class CssTokenizer {

    private final String input;
    private int pos;

    private CssTokenizer(String input) {
        this.input = input == null ? "" : input;
    }

    public static List<CssToken> tokenize(String css) {
        CssTokenizer tokenizer = new CssTokenizer(css);
        List<CssToken> tokens = new ArrayList<>();
        CssToken token;
        while ((token = tokenizer.next()) != null) {
            tokens.add(token);
        }
        return tokens;
    }

    private CssToken next() {
        while (pos < input.length()) {
            int start = pos;
            char c = input.charAt(pos);

            // コメントは読み飛ばす
            if (c == '/' && peekAt(1) == '*') {
                int end = input.indexOf("*/", pos + 2);
                pos = end < 0 ? input.length() : end + 2;
                continue;
            }
            if (Character.isWhitespace(c)) {
                while (pos < input.length() && Character.isWhitespace(input.charAt(pos))) pos++;
                return token(CssToken.Kind.WHITESPACE, start);
            }
            if (c == '"' || c == '\'') return consumeString(c, start);
            if (c == '#') {
                if (isIdentChar(peekAt(1)) || peekAt(1) == '-') {
                    pos++;
                    consumeIdent();
                    return token(CssToken.Kind.HASH, start);
                }
                pos++;
                return token(CssToken.Kind.DELIM, start);
            }
            if (c == '@') {
                if (isIdentStartAt(pos + 1)) {
                    pos++;
                    consumeIdent();
                    return token(CssToken.Kind.AT_KEYWORD, start);
                }
                pos++;
                return token(CssToken.Kind.DELIM, start);
            }
            if (c == '<' && input.startsWith("<!--", pos)) {
                pos += 4;
                return token(CssToken.Kind.DELIM, start);
            }
            if (c == '-' && input.startsWith("-->", pos)) {
                pos += 3;
                return token(CssToken.Kind.DELIM, start);
            }
            if (isDigit(c) || ((c == '+' || c == '-' || c == '.') && isNumberStart())) {
                return consumeNumeric(start);
            }
            if (isIdentStartAt(pos)) {
                return consumeIdentOrFunction(start);
            }
            // その他の1文字（{}()[]:;, 等）
            pos++;
            return token(CssToken.Kind.DELIM, start);
        }
        return null;
    }

    private CssToken consumeString(char quote, int start) {
        pos++; // 開始引用符
        while (pos < input.length()) {
            char c = input.charAt(pos);
            if (c == '\\') {
                pos += 2; // エスケープは次の文字ごと読み飛ばす
                continue;
            }
            if (c == quote) {
                pos++;
                return token(CssToken.Kind.STRING, start);
            }
            if (c == '\n') {
                return token(CssToken.Kind.BAD_STRING, start);
            }
            pos++;
        }
        return token(CssToken.Kind.STRING, start);
    }

    private CssToken consumeNumeric(int start) {
        if (input.charAt(pos) == '+' || input.charAt(pos) == '-') pos++;
        while (pos < input.length() && isDigit(input.charAt(pos))) pos++;
        if (pos < input.length() && input.charAt(pos) == '.'
                && isDigit(peekAt(1))) {
            pos++;
            while (pos < input.length() && isDigit(input.charAt(pos))) pos++;
        }
        if (pos < input.length() && (input.charAt(pos) == 'e' || input.charAt(pos) == 'E')) {
            int save = pos;
            pos++;
            if (pos < input.length() && (input.charAt(pos) == '+' || input.charAt(pos) == '-')) pos++;
            if (pos < input.length() && isDigit(input.charAt(pos))) {
                while (pos < input.length() && isDigit(input.charAt(pos))) pos++;
            } else {
                pos = save;
            }
        }
        if (pos < input.length() && input.charAt(pos) == '%') {
            pos++;
            return token(CssToken.Kind.PERCENTAGE, start);
        }
        if (isIdentStartAt(pos)) {
            consumeIdent();
            return token(CssToken.Kind.DIMENSION, start);
        }
        return token(CssToken.Kind.NUMBER, start);
    }

    private CssToken consumeIdentOrFunction(int start) {
        consumeIdent();
        String name = input.substring(start, pos);
        if (pos < input.length() && input.charAt(pos) == '(') {
            pos++;
            if (name.equalsIgnoreCase("url")) {
                // 引用符なし URL は ')' までを単一トークンにする
                int save = pos;
                while (pos < input.length() && Character.isWhitespace(input.charAt(pos))) pos++;
                if (pos < input.length() && (input.charAt(pos) == '"' || input.charAt(pos) == '\'')) {
                    pos = save;
                    return token(CssToken.Kind.FUNCTION, start);
                }
                while (pos < input.length() && input.charAt(pos) != ')') pos++;
                String raw = input.substring(save, pos).trim();
                CssToken url = new CssToken(CssToken.Kind.URL, raw, start, pos);
                if (pos < input.length()) pos++; // ')'
                return url;
            }
            return token(CssToken.Kind.FUNCTION, start);
        }
        return token(CssToken.Kind.IDENT, start);
    }

    private void consumeIdent() {
        while (pos < input.length()) {
            char c = input.charAt(pos);
            if (c == '\\' && pos + 1 < input.length()) {
                pos += 2;
                continue;
            }
            if (isIdentChar(c)) {
                pos++;
                continue;
            }
            break;
        }
    }

    private boolean isNumberStart() {
        // 現在位置は符号または '.'。続く文字で数値かどうか判定する
        int i = pos;
        char c = input.charAt(i);
        if (c == '+' || c == '-') i++;
        if (i < input.length() && isDigit(input.charAt(i))) return true;
        return i + 1 < input.length() && input.charAt(i) == '.' && isDigit(input.charAt(i + 1));
    }

    private boolean isIdentStartAt(int index) {
        if (index >= input.length()) return false;
        char c = input.charAt(index);
        if (c == '-') {
            return index + 1 < input.length()
                    && (isIdentChar(input.charAt(index + 1)) || input.charAt(index + 1) == '-');
        }
        return isIdentChar(c) && !isDigit(c) || c == '\\' || c >= 0x80;
    }

    private boolean isIdentChar(char c) {
        return Character.isLetterOrDigit(c) || c == '-' || c == '_' || c >= 0x80;
    }

    private boolean isDigit(char c) {
        return c >= '0' && c <= '9';
    }

    private char peekAt(int offset) {
        return pos + offset < input.length() ? input.charAt(pos + offset) : '\0';
    }

    private CssToken token(CssToken.Kind kind, int start) {
        return new CssToken(kind, input.substring(start, pos), start, pos);
    }
}
