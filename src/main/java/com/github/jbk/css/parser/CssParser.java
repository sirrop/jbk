package com.github.jbk.css.parser;

import com.github.jbk.css.style.CssDeclaration;
import com.github.jbk.css.style.StyleRule;
import com.github.jbk.css.style.Stylesheet;
import com.github.jbk.css.tokenizer.CssToken;
import com.github.jbk.css.tokenizer.CssTokenizer;

import java.util.ArrayList;
import java.util.List;

/**
 * CSS パーサー（仕様書 7.2）。字句解析は {@link CssTokenizer} に分離し、
 * ここではトークン列からルールと宣言を構築する構文解析に専念する。
 *
 * <p>文字列・コメントはトークナイザーが原子化するため、
 * 文字列中の波括弧やセミコロンが構文を壊すことはない。</p>
 *
 * <p>At-rule は内容を解釈せず {@link Stylesheet.AtRule} として保持する
 * （@media 等の評価は未対応であることを明示する）。
 * 構文エラーは可能な範囲で回復する（不正な宣言は読み飛ばす）。</p>
 */
public final class CssParser {

    private final String source;
    private final List<CssToken> tokens;
    private int pos;

    private CssParser(String css) {
        this.source = css == null ? "" : css;
        this.tokens = CssTokenizer.tokenize(this.source);
    }

    public static Stylesheet parse(String css) {
        return new CssParser(css).parseStylesheet();
    }

    /** style 属性などの宣言リストだけを解析する。 */
    public static List<CssDeclaration> parseDeclarations(String text) {
        CssParser parser = new CssParser(text);
        return parser.parseDeclarationsFrom(parser.tokens);
    }

    // ---------------------------------------------------------------

    private Stylesheet parseStylesheet() {
        List<StyleRule> rules = new ArrayList<>();
        List<Stylesheet.AtRule> atRules = new ArrayList<>();
        while (!eof()) {
            CssToken token = peek();
            if (token.kind() == CssToken.Kind.WHITESPACE) {
                pos++;
            } else if (token.kind() == CssToken.Kind.AT_KEYWORD) {
                atRules.add(readAtRule());
            } else if (token.isDelim("}") || token.isDelim("<!--") || token.isDelim("-->")) {
                pos++; // 迷子の閉じ括弧や CDO/CDC は読み飛ばす
            } else {
                StyleRule rule = readStyleRule();
                if (rule != null) rules.add(rule);
            }
        }
        return new Stylesheet(rules, atRules);
    }

    private StyleRule readStyleRule() {
        int selectorStart = -1;
        int selectorEnd = -1;
        int parenDepth = 0;
        while (!eof()) {
            CssToken token = peek();
            if (token.isDelim("{") && parenDepth == 0) {
                selectorEnd = token.start();
                pos++;
                break;
            }
            if (token.isDelim("(") || token.kind() == CssToken.Kind.FUNCTION) parenDepth++;
            else if (token.isDelim(")")) parenDepth--;
            if (selectorStart < 0 && token.kind() != CssToken.Kind.WHITESPACE) {
                selectorStart = token.start();
            }
            pos++;
        }
        if (selectorStart < 0 || selectorEnd < 0) return null;
        String selector = source.substring(selectorStart, selectorEnd).trim();

        // ブロックのトークン範囲を決める（波括弧の対応。文字列は単一トークンなので影響しない）
        List<CssToken> blockTokens = new ArrayList<>();
        int braceDepth = 1;
        while (!eof()) {
            CssToken token = peek();
            pos++;
            if (token.isDelim("{")) braceDepth++;
            else if (token.isDelim("}")) {
                braceDepth--;
                if (braceDepth == 0) break;
            }
            blockTokens.add(token);
        }
        if (selector.isEmpty()) return null;
        return new StyleRule(selector, parseDeclarationsFrom(blockTokens));
    }

    private Stylesheet.AtRule readAtRule() {
        CssToken at = peek();
        pos++;
        String name = at.text().substring(1);
        int preludeStart = -1;
        int parenDepth = 0;
        while (!eof()) {
            CssToken token = peek();
            if (token.isDelim(";") && parenDepth == 0) {
                String prelude = preludeStart < 0 ? ""
                        : source.substring(preludeStart, token.start()).trim();
                pos++;
                return new Stylesheet.AtRule(name, prelude, null);
            }
            if (token.isDelim("{") && parenDepth == 0) {
                String prelude = preludeStart < 0 ? ""
                        : source.substring(preludeStart, token.start()).trim();
                pos++;
                int contentStart = token.end();
                int depth = 1;
                int contentEnd = source.length();
                while (!eof()) {
                    CssToken inner = peek();
                    pos++;
                    if (inner.isDelim("{")) depth++;
                    else if (inner.isDelim("}")) {
                        depth--;
                        if (depth == 0) {
                            contentEnd = inner.start();
                            break;
                        }
                    }
                }
                return new Stylesheet.AtRule(name, prelude, source.substring(contentStart, contentEnd));
            }
            if (token.isDelim("(") || token.kind() == CssToken.Kind.FUNCTION) parenDepth++;
            else if (token.isDelim(")")) parenDepth--;
            if (preludeStart < 0 && token.kind() != CssToken.Kind.WHITESPACE) {
                preludeStart = token.start();
            }
            pos++;
        }
        return new Stylesheet.AtRule(name, "", null);
    }

    // ---------------------------------------------------------------
    // 宣言
    // ---------------------------------------------------------------

    private List<CssDeclaration> parseDeclarationsFrom(List<CssToken> blockTokens) {
        List<CssDeclaration> declarations = new ArrayList<>();
        List<CssToken> chunk = new ArrayList<>();
        int parenDepth = 0;
        int braceDepth = 0;
        int bracketDepth = 0;
        for (CssToken token : blockTokens) {
            // Component Value の入れ子（括弧・波括弧・角括弧）の中の ';' では分割しない
            if (token.isDelim("(") || token.kind() == CssToken.Kind.FUNCTION) parenDepth++;
            else if (token.isDelim(")")) parenDepth--;
            else if (token.isDelim("{")) braceDepth++;
            else if (token.isDelim("}")) braceDepth--;
            else if (token.isDelim("[")) bracketDepth++;
            else if (token.isDelim("]")) bracketDepth--;
            if (token.isDelim(";") && parenDepth == 0 && braceDepth == 0 && bracketDepth == 0) {
                addDeclaration(declarations, chunk);
                chunk = new ArrayList<>();
                continue;
            }
            chunk.add(token);
        }
        addDeclaration(declarations, chunk);
        return declarations;
    }

    private void addDeclaration(List<CssDeclaration> out, List<CssToken> chunk) {
        // 先頭のプロパティ名（IDENT）と ':' を探す
        int i = 0;
        while (i < chunk.size() && chunk.get(i).kind() == CssToken.Kind.WHITESPACE) i++;
        if (i >= chunk.size() || chunk.get(i).kind() != CssToken.Kind.IDENT) return;
        String property = chunk.get(i).text().toLowerCase(java.util.Locale.ROOT);
        i++;
        while (i < chunk.size() && chunk.get(i).kind() == CssToken.Kind.WHITESPACE) i++;
        if (i >= chunk.size() || !chunk.get(i).isDelim(":")) return;

        // 末尾の !important を検出する
        int end = chunk.size() - 1;
        while (end >= 0 && chunk.get(end).kind() == CssToken.Kind.WHITESPACE) end--;
        boolean important = false;
        int lastValueToken = chunk.size() - 1;
        if (end >= 1
                && chunk.get(end).kind() == CssToken.Kind.IDENT
                && chunk.get(end).text().equalsIgnoreCase("important")) {
            int bang = end - 1;
            while (bang >= 0 && chunk.get(bang).kind() == CssToken.Kind.WHITESPACE) bang--;
            if (bang >= 0 && chunk.get(bang).isDelim("!")) {
                important = true;
                lastValueToken = bang - 1;
            }
        }
        // 値はトークン列から再構成する（コメントはトークナイザーが除去済みのため混入しない）
        StringBuilder value = new StringBuilder();
        for (int t = i + 1; t <= lastValueToken && t < chunk.size(); t++) {
            value.append(chunk.get(t).text());
        }
        String valueText = value.toString().trim();
        if (!valueText.isEmpty()) {
            out.add(new CssDeclaration(property, valueText, important));
        }
    }

    private boolean eof() {
        return pos >= tokens.size();
    }

    private CssToken peek() {
        return tokens.get(pos);
    }
}
