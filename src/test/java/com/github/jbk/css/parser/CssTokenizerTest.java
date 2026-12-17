package com.github.jbk.css.parser;

import com.github.jbk.css.style.Stylesheet;
import com.github.jbk.css.tokenizer.CssToken;
import com.github.jbk.css.tokenizer.CssTokenizer;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * CSS Tokenizer と、それに伴う Parser の堅牢性の回帰テスト
 * （第2回レビュー指摘: 文字列・コメント内の特殊文字で構文が崩れないこと）。
 */
class CssTokenizerTest {

    @Test
    void stringWithBraceDoesNotBreakParsing() {
        Stylesheet sheet = CssParser.parse("p { content: \"}\"; color: red; } div { color: blue; }");
        assertEquals(2, sheet.rules().size());
        assertEquals("red", sheet.rules().get(0).declarations().get(1).value());
        assertEquals("blue", sheet.rules().get(1).declarations().get(0).value());
    }

    @Test
    void commentWithBraceDoesNotBreakParsing() {
        Stylesheet sheet = CssParser.parse("/* } { */ p { color: green; }");
        assertEquals(1, sheet.rules().size());
        assertEquals("green", sheet.rules().get(0).declarations().get(0).value());
    }

    @Test
    void escapedQuoteInString() {
        Stylesheet sheet = CssParser.parse("p { content: \"a\\\"}b\"; width: 1px; }");
        assertEquals(2, sheet.rules().get(0).declarations().size());
        assertEquals("1px", sheet.rules().get(0).declarations().get(1).value());
    }

    @Test
    void tokenizerProducesExpectedKinds() {
        List<CssToken> tokens = CssTokenizer.tokenize("@media screen { width: 10.5px; }");
        assertEquals(CssToken.Kind.AT_KEYWORD, tokens.get(0).kind());
        assertTrue(tokens.stream().anyMatch(t -> t.kind() == CssToken.Kind.DIMENSION
                && t.text().equals("10.5px")));
    }

    @Test
    void unquotedUrlIsSingleToken() {
        List<CssToken> tokens = CssTokenizer.tokenize("background: url(image.png);");
        assertTrue(tokens.stream().anyMatch(t -> t.kind() == CssToken.Kind.URL
                && t.text().equals("image.png")));
    }
}
