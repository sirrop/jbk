package com.github.jbk.css.selector;

import com.github.jbk.dom.Element;
import com.github.jbk.dom.ElementImpl;
import com.github.jbk.dom.Node;

import java.util.ArrayList;
import java.util.List;

/**
 * CSS セレクタの解析とマッチング（Phase 2 の基本対応、Phase 3 で拡張）。
 *
 * <p>対応範囲（仕様書 7.3 のうち Phase 2 で対応するもの）:</p>
 * <ul>
 *   <li>Type Selector / Universal Selector</li>
 *   <li>Class Selector / ID Selector</li>
 *   <li>Attribute Selector（存在、=、~=、|=、^=、$=、*=）</li>
 *   <li>Descendant / Child / Adjacent Sibling / General Sibling Combinator</li>
 *   <li>セレクタリスト（カンマ区切り）</li>
 * </ul>
 *
 * <p>未対応: 擬似クラス / 擬似要素（Phase 3）。未対応の記法は
 * {@link IllegalArgumentException} で明示する（独自挙動を導入しない）。</p>
 */
public final class Selector {

    enum Combinator { DESCENDANT, CHILD, ADJACENT_SIBLING, GENERAL_SIBLING }

    sealed interface SimpleSelector {
        boolean matches(ElementImpl element);

        record Type(String name) implements SimpleSelector {
            @Override
            public boolean matches(ElementImpl e) {
                return "*".equals(name) || e.getLocalName().equals(name);
            }
        }

        record Id(String id) implements SimpleSelector {
            @Override
            public boolean matches(ElementImpl e) {
                return id.equals(e.getAttribute("id"));
            }
        }

        record ClassName(String className) implements SimpleSelector {
            @Override
            public boolean matches(ElementImpl e) {
                return e.hasClass(className);
            }
        }

        record Attribute(String name, String operator, String value) implements SimpleSelector {
            @Override
            public boolean matches(ElementImpl e) {
                String actual = e.getAttribute(name);
                if (operator == null) return actual != null;
                if (actual == null) return false;
                return switch (operator) {
                    case "=" -> actual.equals(value);
                    case "~=" -> List.of(actual.trim().split("\\s+")).contains(value);
                    case "|=" -> actual.equals(value) || actual.startsWith(value + "-");
                    case "^=" -> !value.isEmpty() && actual.startsWith(value);
                    case "$=" -> !value.isEmpty() && actual.endsWith(value);
                    case "*=" -> !value.isEmpty() && actual.contains(value);
                    default -> false;
                };
            }
        }
    }

    /** 複合セレクタ（空白なしの並び）。すべて一致すればマッチ。 */
    record Compound(List<SimpleSelector> parts) {
        boolean matches(ElementImpl e) {
            for (SimpleSelector part : parts) {
                if (!part.matches(e)) return false;
            }
            return true;
        }
    }

    /** 複合セレクタとコンビネータの列。左から右へ。 */
    record Complex(List<Compound> compounds, List<Combinator> combinators) {
    }

    private final List<Complex> complexes;

    private Selector(List<Complex> complexes) {
        this.complexes = complexes;
    }

    public static Selector parse(String selectors) {
        if (selectors == null || selectors.isBlank()) {
            throw new IllegalArgumentException("Selector must not be blank");
        }
        List<Complex> complexes = new ArrayList<>();
        for (String part : splitTopLevel(selectors)) {
            complexes.add(new Parser(part.trim()).parseComplex());
        }
        return new Selector(complexes);
    }

    public boolean matches(Element element) {
        if (!(element instanceof ElementImpl impl)) return false;
        for (Complex complex : complexes) {
            if (matchesComplex(impl, complex, complex.compounds().size() - 1)) {
                return true;
            }
        }
        return false;
    }

    /** 右端の複合セレクタから左へ辿るマッチング。 */
    private boolean matchesComplex(ElementImpl element, Complex complex, int index) {
        if (!complex.compounds().get(index).matches(element)) return false;
        if (index == 0) return true;
        Combinator combinator = complex.combinators().get(index - 1);
        return switch (combinator) {
            case CHILD -> element.getParentNode() instanceof ElementImpl parent
                    && matchesComplex(parent, complex, index - 1);
            case DESCENDANT -> {
                Node node = element.getParentNode();
                while (node != null) {
                    if (node instanceof ElementImpl ancestor && matchesComplex(ancestor, complex, index - 1)) {
                        yield true;
                    }
                    node = node.getParentNode();
                }
                yield false;
            }
            case ADJACENT_SIBLING -> element.getPreviousSibling() instanceof ElementImpl prev
                    ? matchesComplex(prev, complex, index - 1)
                    : previousElementSibling(element) instanceof ElementImpl prevEl
                    && matchesComplex(prevEl, complex, index - 1);
            case GENERAL_SIBLING -> {
                Node sib = previousElementSibling(element);
                while (sib instanceof ElementImpl sibEl) {
                    if (matchesComplex(sibEl, complex, index - 1)) yield true;
                    sib = previousElementSibling(sibEl);
                }
                yield false;
            }
        };
    }

    private static Node previousElementSibling(ElementImpl element) {
        Node node = element.getPreviousSibling();
        while (node != null && !(node instanceof Element)) {
            node = node.getPreviousSibling();
        }
        return node;
    }

    private static List<String> splitTopLevel(String selectors) {
        List<String> parts = new ArrayList<>();
        int depth = 0;
        int start = 0;
        for (int i = 0; i < selectors.length(); i++) {
            char c = selectors.charAt(i);
            if (c == '[' || c == '(') depth++;
            else if (c == ']' || c == ')') depth--;
            else if (c == ',' && depth == 0) {
                parts.add(selectors.substring(start, i));
                start = i + 1;
            }
        }
        parts.add(selectors.substring(start));
        return parts;
    }

    // ---------------------------------------------------------------
    // パーサー
    // ---------------------------------------------------------------

    private static final class Parser {
        private final String source;
        private int pos;

        Parser(String source) {
            this.source = source;
        }

        Complex parseComplex() {
            List<Compound> compounds = new ArrayList<>();
            List<Combinator> combinators = new ArrayList<>();
            compounds.add(parseCompound());
            while (true) {
                boolean hadWhitespace = skipWhitespace();
                if (eof()) break;
                char c = peek();
                Combinator combinator;
                if (c == '>') {
                    pos++;
                    combinator = Combinator.CHILD;
                    skipWhitespace();
                } else if (c == '+') {
                    pos++;
                    combinator = Combinator.ADJACENT_SIBLING;
                    skipWhitespace();
                } else if (c == '~') {
                    pos++;
                    combinator = Combinator.GENERAL_SIBLING;
                    skipWhitespace();
                } else if (hadWhitespace) {
                    combinator = Combinator.DESCENDANT;
                } else {
                    throw new IllegalArgumentException("Unexpected character in selector: '" + c + "'");
                }
                combinators.add(combinator);
                compounds.add(parseCompound());
            }
            return new Complex(compounds, combinators);
        }

        private Compound parseCompound() {
            List<SimpleSelector> parts = new ArrayList<>();
            if (!eof() && (Character.isLetter(peek()) || peek() == '*')) {
                if (peek() == '*') {
                    pos++;
                    parts.add(new SimpleSelector.Type("*"));
                } else {
                    parts.add(new SimpleSelector.Type(readIdentifier().toLowerCase(java.util.Locale.ROOT)));
                }
            }
            while (!eof()) {
                char c = peek();
                if (c == '#') {
                    pos++;
                    parts.add(new SimpleSelector.Id(readIdentifier()));
                } else if (c == '.') {
                    pos++;
                    parts.add(new SimpleSelector.ClassName(readIdentifier()));
                } else if (c == '[') {
                    parts.add(readAttribute());
                } else if (c == ':') {
                    throw new IllegalArgumentException(
                            "Pseudo-classes/elements are not supported yet (Phase 3): " + source);
                } else {
                    break;
                }
            }
            if (parts.isEmpty()) {
                throw new IllegalArgumentException("Empty compound selector in: " + source);
            }
            return new Compound(parts);
        }

        private SimpleSelector readAttribute() {
            pos++; // '['
            skipWhitespace();
            String name = readIdentifier().toLowerCase(java.util.Locale.ROOT);
            skipWhitespace();
            if (!eof() && peek() == ']') {
                pos++;
                return new SimpleSelector.Attribute(name, null, null);
            }
            String operator;
            if (pos + 1 < source.length() && source.charAt(pos + 1) == '='
                    && "~|^$*".contains(String.valueOf(source.charAt(pos)))) {
                operator = source.substring(pos, pos + 2);
                pos += 2;
            } else if (!eof() && peek() == '=') {
                operator = "=";
                pos++;
            } else {
                throw new IllegalArgumentException("Invalid attribute selector: " + source);
            }
            skipWhitespace();
            String value;
            if (!eof() && (peek() == '"' || peek() == '\'')) {
                char quote = source.charAt(pos++);
                int start = pos;
                while (!eof() && source.charAt(pos) != quote) pos++;
                value = source.substring(start, pos);
                if (!eof()) pos++; // closing quote
            } else {
                value = readIdentifier();
            }
            skipWhitespace();
            if (!eof() && peek() == ']') pos++;
            return new SimpleSelector.Attribute(name, operator, value);
        }

        private String readIdentifier() {
            int start = pos;
            while (!eof()) {
                char c = source.charAt(pos);
                if (Character.isLetterOrDigit(c) || c == '-' || c == '_') pos++;
                else break;
            }
            if (start == pos) {
                throw new IllegalArgumentException("Expected identifier in selector: " + source);
            }
            return source.substring(start, pos);
        }

        private boolean skipWhitespace() {
            boolean had = false;
            while (!eof() && Character.isWhitespace(source.charAt(pos))) {
                pos++;
                had = true;
            }
            return had;
        }

        private boolean eof() {
            return pos >= source.length();
        }

        private char peek() {
            return source.charAt(pos);
        }
    }
}
