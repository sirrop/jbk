package com.github.jbk.html.tokenizer;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tokenizer の単体テスト。
 * ケースは WPT / html5lib-tests の tokenization 観点を参考にした
 * JBK 独自の最小ケース（対応範囲は docs/WPT.md 参照）。
 */
class HtmlTokenizerTest {

    private List<Token> tokenize(String html) {
        return new HtmlTokenizer(html).tokenize();
    }

    @Test
    void startAndEndTagWithText() {
        List<Token> tokens = tokenize("<p>Hello</p>");
        assertEquals(new Token.StartTag("p", java.util.Map.of(), false), tokens.get(0));
        assertEquals(new Token.Characters("Hello"), tokens.get(1));
        assertEquals(new Token.EndTag("p"), tokens.get(2));
        assertTrue(tokens.get(3) instanceof Token.EndOfFile);
    }

    @Test
    void attributesQuotedUnquotedAndBoolean() {
        List<Token> tokens = tokenize("<input type=\"text\" value=abc disabled>");
        Token.StartTag tag = (Token.StartTag) tokens.get(0);
        assertEquals("text", tag.attributes().get("type"));
        assertEquals("abc", tag.attributes().get("value"));
        assertEquals("", tag.attributes().get("disabled"));
    }

    @Test
    void duplicateAttributeKeepsFirst() {
        List<Token> tokens = tokenize("<div id=\"a\" id=\"b\">");
        Token.StartTag tag = (Token.StartTag) tokens.get(0);
        assertEquals("a", tag.attributes().get("id"));
    }

    @Test
    void selfClosingTag() {
        List<Token> tokens = tokenize("<br/>");
        assertTrue(((Token.StartTag) tokens.get(0)).selfClosing());
    }

    @Test
    void commentAndDoctype() {
        List<Token> tokens = tokenize("<!DOCTYPE html><!-- hi --><p>x</p>");
        assertEquals("html", ((Token.Doctype) tokens.get(0)).name());
        assertEquals(" hi ", ((Token.Comment) tokens.get(1)).data());
    }

    @Test
    void characterReferencesInTextAndAttributes() {
        List<Token> tokens = tokenize("<p title=\"a &amp; b\">&lt;x&gt; &#65; &#x42; &nbsp;</p>");
        Token.StartTag tag = (Token.StartTag) tokens.get(0);
        assertEquals("a & b", tag.attributes().get("title"));
        assertEquals("<x> A B  ", ((Token.Characters) tokens.get(1)).data());
    }

    @Test
    void scriptIsRawText() {
        List<Token> tokens = tokenize("<script>if (a < b) { s = \"</p>\"; }</script>");
        assertEquals("script", ((Token.StartTag) tokens.get(0)).name());
        assertEquals("if (a < b) { s = \"</p>\"; }", ((Token.Characters) tokens.get(1)).data());
        assertEquals(new Token.EndTag("script"), tokens.get(2));
    }

    @Test
    void titleIsRcdataAndDecodesReferences() {
        List<Token> tokens = tokenize("<title>a &amp; <b> c</title>");
        assertEquals("a & <b> c", ((Token.Characters) tokens.get(1)).data());
    }

    @Test
    void strayLessThanIsText() {
        List<Token> tokens = tokenize("a < b");
        assertEquals(new Token.Characters("a < b"), tokens.get(0));
    }

    @Test
    void tagNamesAndAttributeNamesAreLowercased() {
        List<Token> tokens = tokenize("<DIV CLASS=\"Box\">");
        Token.StartTag tag = (Token.StartTag) tokens.get(0);
        assertEquals("div", tag.name());
        assertEquals("Box", tag.attributes().get("class"));
    }
}
