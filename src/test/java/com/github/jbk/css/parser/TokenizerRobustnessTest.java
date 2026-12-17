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
    void semicolonInsideBracketsIsNotSplit() {
        List<CssDeclaration> declarations = CssParser.parseDeclarations("--x: [a;b]; color: red");
        assertEquals(2, declarations.size());
        assertEquals("red", declarations.get(1).value());
    }
}
