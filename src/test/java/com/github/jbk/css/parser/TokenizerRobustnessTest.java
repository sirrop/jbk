package com.github.jbk.css.parser;

import com.github.jbk.css.style.CssDeclaration;
import com.github.jbk.css.style.Stylesheet;
import com.github.jbk.css.tokenizer.CssToken;
import com.github.jbk.css.tokenizer.CssTokenizer;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 第3回レビュー指摘の回帰テスト:
 * CssTokenizer が不正入力でも停止すること（無限ループ・範囲外例外の防止）、
 * エスケープのトークン境界、宣言分割のブロック深度。
 */
class TokenizerRobustnessTest {

    @Test
    void trailingBackslashDoesNotHang() {
        assertTimeoutPreemptively(Duration.ofSeconds(2), () -> {
            CssTokenizer.tokenize("p { color: red; \\");
            CssTokenizer.tokenize("\\");
            CssTokenizer.tokenize("p { content: \"abc\\");
            CssTokenizer.tokenize("\\-\\");
        });
    }

    @Test
    void trailingBackslashInStringDoesNotThrow() {
        assertTimeoutPreemptively(Duration.ofSeconds(2), () -> {
            List<CssToken> tokens = CssTokenizer.tokenize("\"abc\\");
            assertEquals(CssToken.Kind.STRING, tokens.get(0).kind());
        });
    }

    @Test
    void hexEscapeIsSingleIdentToken() {
        // .\31 23 はクラス名 "123" のエスケープ表記。デコードはしないが
        // トークン境界は正しく保たれること（空白はエスケープの一部）
        List<CssToken> tokens = CssTokenizer.tokenize(".\\31 23 { color: red; }");
        assertTrue(tokens.stream().anyMatch(t -> t.kind() == CssToken.Kind.IDENT
                && t.text().equals("\\31 23")), "tokens: " + tokens);
    }

    @Test
    void simpleEscapeConsumesNextChar() {
        List<CssToken> tokens = CssTokenizer.tokenize(".a\\:b { }");
        assertTrue(tokens.stream().anyMatch(t -> t.kind() == CssToken.Kind.IDENT
                && t.text().equals("a\\:b")), "tokens: " + tokens);
    }

    @Test
    void customPropertyWithBracesIsNotSplit() {
        Stylesheet sheet = CssParser.parse(
                "div { --example: { color: red; background: blue; }; width: 1px; }");
        assertEquals(1, sheet.rules().size());
        List<CssDeclaration> declarations = sheet.rules().get(0).declarations();
        assertEquals(2, declarations.size());
        assertEquals("--example", declarations.get(0).property());
        assertTrue(declarations.get(0).value().contains("background: blue"),
                "波括弧内のセミコロンで分割されないこと: " + declarations.get(0).value());
        assertEquals("width", declarations.get(1).property());
    }

    @Test
    void stringLineContinuationWithCrlfIsNotBadString() {
        // バックスラッシュ + CRLF は行継続。CR だけ消費して LF を残すと BAD_STRING になる
        List<CssToken> tokens = CssTokenizer.tokenize("\"foo\\\r\nbar\"");
        assertEquals(CssToken.Kind.STRING, tokens.get(0).kind());
        List<CssToken> lf = CssTokenizer.tokenize("\"foo\\\nbar\"");
        assertEquals(CssToken.Kind.STRING, lf.get(0).kind());
    }

    @Test
    void backslashNewlineEndsIdentifier() {
        // 識別子ではバックスラッシュ+改行は有効なエスケープではないため、
        // 識別子はそこで終わり、バックスラッシュは独立した DELIM になる
        List<CssToken> tokens = CssTokenizer.tokenize(".foo\\\nbar { }");
        var kinds = tokens.stream().map(CssToken::kind).toList();
        int foo = -1, delim = -1, bar = -1;
        for (int i = 0; i < tokens.size(); i++) {
            if (tokens.get(i).text().equals("foo")) foo = i;
            if (tokens.get(i).kind() == CssToken.Kind.DELIM && tokens.get(i).text().equals("\\")) delim = i;
            if (tokens.get(i).text().equals("bar")) bar = i;
        }
        assertTrue(foo >= 0 && delim > foo && bar > delim,
                "foo / \\ / bar の順になること: " + tokens + " kinds=" + kinds);
    }

    @Test
    void hyphenFollowedByEscapeStartsIdentifier() {
        // .-\31 23 のようなクラス名も 1 つの IDENT として認識される
        List<CssToken> tokens = CssTokenizer.tokenize(".-\\31 23 { }");
        assertTrue(tokens.stream().anyMatch(t -> t.kind() == CssToken.Kind.IDENT
                && t.text().equals("-\\31 23")), "tokens: " + tokens);
    }

    @Test
    void onlyCssWhitespaceIsWhitespace() {
        // U+000B (VT) は Java では空白だが CSS では空白ではない → DELIM になる
        List<CssToken> tokens = CssTokenizer.tokenize("a\u000Bb");
        assertTrue(tokens.stream().noneMatch(t -> t.kind() == CssToken.Kind.WHITESPACE),
                "tokens: " + tokens);
        assertTrue(tokens.stream().anyMatch(t -> t.kind() == CssToken.Kind.DELIM
                && t.text().equals("\u000B")), "tokens: " + tokens);
    }

    @Test
    void hexEscapeConsumesCrlfAsOneWhitespace() {
        List<CssToken> tokens = CssTokenizer.tokenize(".\\31\r\n23 { }");
        assertTrue(tokens.stream().anyMatch(t -> t.kind() == CssToken.Kind.IDENT
                && t.text().equals("\\31\r\n23")), "tokens: " + tokens);
    }

    @Test
    void hashFollowedByEscapeIsHashToken() {
        List<CssToken> tokens = CssTokenizer.tokenize("#\\31 23 { }");
        assertEquals(CssToken.Kind.HASH, tokens.get(0).kind());
        assertEquals("#\\31 23", tokens.get(0).text());
        // エスケープでない場合は従来どおり
        assertEquals(CssToken.Kind.HASH, CssTokenizer.tokenize("#main { }").get(0).kind());
        assertEquals(CssToken.Kind.DELIM, CssTokenizer.tokenize("# { }").get(0).kind());
    }

    @Test
    void semicolonInsideBracketsIsNotSplit() {
        List<CssDeclaration> declarations = CssParser.parseDeclarations("--x: [a;b]; color: red");
        assertEquals(2, declarations.size());
        assertEquals("red", declarations.get(1).value());
    }
}
