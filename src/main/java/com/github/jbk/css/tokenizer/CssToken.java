package com.github.jbk.css.tokenizer;

/**
 * CSS トークン。text は原文の切り出し（start 以上 end 未満）。
 *
 * @param kind トークン種別
 * @param text 原文テキスト
 * @param start 開始オフセット
 * @param end 終了オフセット
 */
public record CssToken(Kind kind, String text, int start, int end) {

    public enum Kind {
        WHITESPACE,
        IDENT,
        FUNCTION,
        AT_KEYWORD,
        HASH,
        STRING,
        BAD_STRING,
        NUMBER,
        PERCENTAGE,
        DIMENSION,
        URL,
        DELIM
    }

    public boolean isDelim(String text) {
        return kind == Kind.DELIM && this.text.equals(text);
    }
}
