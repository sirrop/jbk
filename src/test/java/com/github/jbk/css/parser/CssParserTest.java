package com.github.jbk.css.parser;

import com.github.jbk.css.style.CssDeclaration;
import com.github.jbk.css.style.Stylesheet;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** CSS Parser の単体テスト（WPT css/css-syntax の観点を参考にした最小サブセット）。 */
class CssParserTest {

    @Test
    void simpleRule() {
        Stylesheet sheet = CssParser.parse("p { color: red; margin: 0 }");
        assertEquals(1, sheet.rules().size());
        assertEquals("p", sheet.rules().get(0).selectorText());
        assertEquals(2, sheet.rules().get(0).declarations().size());
        assertEquals(new CssDeclaration("color", "red", false),
                sheet.rules().get(0).declarations().get(0));
    }

    @Test
    void commentsAreSkipped() {
        Stylesheet sheet = CssParser.parse("/* head */ p /* mid */ { color: /* in */ blue; }");
        assertEquals(1, sheet.rules().size());
        assertEquals("blue", sheet.rules().get(0).declarations().get(0).value());
    }

    @Test
    void importantFlag() {
        List<CssDeclaration> declarations = CssParser.parseDeclarations("color: red !important; top: 1px");
        assertTrue(declarations.get(0).important());
        assertEquals("red", declarations.get(0).value());
    }

    @Test
    void valuesWithParensAndSemicolonsInStrings() {
        Stylesheet sheet = CssParser.parse("div { background: rgb(1, 2, 3); content: \"a;b\"; }");
        assertEquals("rgb(1, 2, 3)", sheet.rules().get(0).declarations().get(0).value());
        assertEquals("\"a;b\"", sheet.rules().get(0).declarations().get(1).value());
    }

    @Test
    void atRuleIsKeptUninterpreted() {
        Stylesheet sheet = CssParser.parse(
                "@media (max-width: 600px) { p { color: red; } } p { color: blue; }");
        assertEquals(1, sheet.rules().size());
        assertEquals(1, sheet.atRules().size());
        assertEquals("media", sheet.atRules().get(0).name());
        assertTrue(sheet.atRules().get(0).content().contains("color: red"));
    }

    @Test
    void invalidDeclarationIsSkipped() {
        Stylesheet sheet = CssParser.parse("p { color red; width: 10px; }");
        assertEquals(1, sheet.rules().get(0).declarations().size());
        assertEquals("width", sheet.rules().get(0).declarations().get(0).property());
    }

    @Test
    void multipleSelectorsKeptAsText() {
        Stylesheet sheet = CssParser.parse("h1, h2 { font-weight: bold; }");
        assertEquals("h1, h2", sheet.rules().get(0).selectorText());
    }
}
