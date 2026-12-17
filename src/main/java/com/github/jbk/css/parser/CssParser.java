package com.github.jbk.css.parser;

import com.github.jbk.css.style.CssDeclaration;
import com.github.jbk.css.style.StyleRule;
import com.github.jbk.css.style.Stylesheet;

import java.util.ArrayList;
import java.util.List;

/**
 * CSS パーサー（仕様書 7.2）。CSS Syntax Module を参考にした部分実装。
 *
 * <p>対応範囲:</p>
 * <ul>
 *   <li>スタイルルール（セレクタ + 宣言ブロック）</li>
 *   <li>宣言（property: value、!important）</li>
 *   <li>コメント（/* *\/）</li>
 *   <li>文字列・括弧を含む値（url(...)、rgb(...) 等）</li>
 *   <li>At-rule は内容を解釈せず {@link Stylesheet.AtRule} として保持する
 *       （@media 等の評価は未対応であることを明示する）</li>
 * </ul>
 *
 * <p>構文エラーは可能な範囲で回復する（不正な宣言は読み飛ばす）。</p>
 */
public final class CssParser {

    private final String input;
    private int pos;

    private CssParser(String input) {
        this.input = input == null ? "" : input;
    }

    public static Stylesheet parse(String css) {
        return new CssParser(css).parseStylesheet();
    }

    /** style 属性などの宣言リストだけを解析する。 */
    public static List<CssDeclaration> parseDeclarations(String text) {
        CssParser parser = new CssParser(text);
        return parser.parseDeclarationBlock(true);
    }

    private Stylesheet parseStylesheet() {
        List<StyleRule> rules = new ArrayList<>();
        List<Stylesheet.AtRule> atRules = new ArrayList<>();
        skipWhitespaceAndComments();
        while (!eof()) {
            if (peek() == '@') {
                atRules.add(readAtRule());
            } else {
                StyleRule rule = readStyleRule();
                if (rule != null) rules.add(rule);
            }
            skipWhitespaceAndComments();
        }
        return new Stylesheet(rules, atRules);
    }

    private StyleRule readStyleRule() {
        int start = pos;
        // セレクタは '{' まで（文字列と括弧を考慮）
        String selectorText = readUntilBlockStart();
        if (selectorText == null) return null;
        List<CssDeclaration> declarations = parseDeclarationBlock(false);
        String selector = selectorText.trim();
        if (selector.isEmpty()) return null;
        return new StyleRule(selector, declarations);
    }

    private String readUntilBlockStart() {
        StringBuilder sb = new StringBuilder();
        int parenDepth = 0;
        while (!eof()) {
            char c = input.charAt(pos);
            if (c == '/' && pos + 1 < input.length() && input.charAt(pos + 1) == '*') {
                skipComment();
                continue;
            }
            if (c == '(') parenDepth++;
            else if (c == ')') parenDepth--;
            else if (c == '{' && parenDepth == 0) {
                pos++;
                return sb.toString();
            } else if (c == '}' && parenDepth == 0) {
                pos++; // 迷子の '}' は読み飛ばす
                return null;
            }
            sb.append(c);
            pos++;
        }
        return null;
    }

    /** 宣言ブロックを読む。eofTerminated の場合は '}' なしで終わってよい。 */
    private List<CssDeclaration> parseDeclarationBlock(boolean eofTerminated) {
        List<CssDeclaration> declarations = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        int parenDepth = 0;
        char quote = 0;
        while (!eof()) {
            char c = input.charAt(pos);
            if (quote != 0) {
                current.append(c);
                if (c == quote) quote = 0;
                pos++;
                continue;
            }
            if (c == '"' || c == '\'') {
                quote = c;
                current.append(c);
                pos++;
                continue;
            }
            if (c == '/' && pos + 1 < input.length() && input.charAt(pos + 1) == '*') {
                skipComment();
                continue;
            }
            if (c == '(') parenDepth++;
            else if (c == ')') parenDepth--;
            else if (c == ';' && parenDepth == 0) {
                addDeclaration(declarations, current.toString());
                current.setLength(0);
                pos++;
                continue;
            } else if (c == '}' && parenDepth == 0) {
                pos++;
                addDeclaration(declarations, current.toString());
                return declarations;
            }
            current.append(c);
            pos++;
        }
        if (eofTerminated) {
            addDeclaration(declarations, current.toString());
        }
        return declarations;
    }

    private void addDeclaration(List<CssDeclaration> out, String text) {
        String trimmed = text.trim();
        if (trimmed.isEmpty()) return;
        int colon = indexOfTopLevelColon(trimmed);
        if (colon < 0) return; // 不正な宣言は読み飛ばす（エラー回復）
        String property = trimmed.substring(0, colon).trim().toLowerCase(java.util.Locale.ROOT);
        String value = trimmed.substring(colon + 1).trim();
        boolean important = false;
        if (value.toLowerCase(java.util.Locale.ROOT).endsWith("!important")) {
            important = true;
            value = value.substring(0, value.length() - "!important".length()).trim();
        }
        if (!property.isEmpty() && !value.isEmpty()) {
            out.add(new CssDeclaration(property, value, important));
        }
    }

    private int indexOfTopLevelColon(String text) {
        int depth = 0;
        char quote = 0;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (quote != 0) {
                if (c == quote) quote = 0;
                continue;
            }
            if (c == '"' || c == '\'') quote = c;
            else if (c == '(') depth++;
            else if (c == ')') depth--;
            else if (c == ':' && depth == 0) return i;
        }
        return -1;
    }

    private Stylesheet.AtRule readAtRule() {
        pos++; // '@'
        String name = readName();
        // prelude は ';' または '{' まで
        StringBuilder prelude = new StringBuilder();
        while (!eof()) {
            char c = input.charAt(pos);
            if (c == ';') {
                pos++;
                return new Stylesheet.AtRule(name, prelude.toString().trim(), null);
            }
            if (c == '{') {
                pos++;
                String content = readBalancedBlock();
                return new Stylesheet.AtRule(name, prelude.toString().trim(), content);
            }
            prelude.append(c);
            pos++;
        }
        return new Stylesheet.AtRule(name, prelude.toString().trim(), null);
    }

    private String readBalancedBlock() {
        StringBuilder sb = new StringBuilder();
        int depth = 1;
        while (!eof()) {
            char c = input.charAt(pos);
            if (c == '{') depth++;
            else if (c == '}') {
                depth--;
                if (depth == 0) {
                    pos++;
                    return sb.toString();
                }
            }
            sb.append(c);
            pos++;
        }
        return sb.toString();
    }

    private String readName() {
        int start = pos;
        while (!eof()) {
            char c = input.charAt(pos);
            if (Character.isLetterOrDigit(c) || c == '-') pos++;
            else break;
        }
        return input.substring(start, pos);
    }

    private void skipWhitespaceAndComments() {
        while (!eof()) {
            if (Character.isWhitespace(input.charAt(pos))) {
                pos++;
            } else if (input.charAt(pos) == '/' && pos + 1 < input.length()
                    && input.charAt(pos + 1) == '*') {
                skipComment();
            } else {
                break;
            }
        }
    }

    private void skipComment() {
        int end = input.indexOf("*/", pos + 2);
        pos = end < 0 ? input.length() : end + 2;
    }

    private boolean eof() {
        return pos >= input.length();
    }

    private char peek() {
        return input.charAt(pos);
    }
}
