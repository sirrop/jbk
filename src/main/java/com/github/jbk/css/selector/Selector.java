package com.github.jbk.css.selector;

import com.github.jbk.dom.Element;
import com.github.jbk.dom.ElementImpl;
import com.github.jbk.dom.Node;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * CSS セレクタの解析とマッチング（仕様書 7.3）。
 *
 * <p>対応範囲:</p>
 * <ul>
 *   <li>Type / Universal / Class / ID / Attribute Selector</li>
 *   <li>Descendant / Child / Adjacent Sibling / General Sibling Combinator</li>
 *   <li>:root、:first-child、:last-child、:nth-child()、:not()、:is()、:where()</li>
 *   <li>セレクタリスト（カンマ区切り）</li>
 * </ul>
 *
 * <p>未対応: 擬似要素、その他の擬似クラス。未対応の記法は
 * {@link IllegalArgumentException} で明示する（独自挙動を導入しない）。</p>
 */
public final class Selector {

    enum Combinator { DESCENDANT, CHILD, ADJACENT_SIBLING, GENERAL_SIBLING }

    /** 詳細度（a=ID 数, b=クラス・属性・擬似クラス数, c=型数）。 */
    public record Specificity(int a, int b, int c) implements Comparable<Specificity> {
        @Override
        public int compareTo(Specificity other) {
            if (a != other.a) return Integer.compare(a, other.a);
            if (b != other.b) return Integer.compare(b, other.b);
            return Integer.compare(c, other.c);
        }

        Specificity plus(Specificity other) {
            return new Specificity(a + other.a, b + other.b, c + other.c);
        }
    }

    sealed interface SimpleSelector {
        boolean matches(ElementImpl element);

        Specificity specificity();

        record Type(String name) implements SimpleSelector {
            @Override
            public boolean matches(ElementImpl e) {
                return "*".equals(name) || e.getLocalName().equals(name);
            }

            @Override
            public Specificity specificity() {
                return "*".equals(name) ? new Specificity(0, 0, 0) : new Specificity(0, 0, 1);
            }
        }

        record Id(String id) implements SimpleSelector {
            @Override
            public boolean matches(ElementImpl e) {
                return id.equals(e.getAttribute("id"));
            }

            @Override
            public Specificity specificity() {
                return new Specificity(1, 0, 0);
            }
        }

        record ClassName(String className) implements SimpleSelector {
            @Override
            public boolean matches(ElementImpl e) {
                return e.hasClass(className);
            }

            @Override
            public Specificity specificity() {
                return new Specificity(0, 1, 0);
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

            @Override
            public Specificity specificity() {
                return new Specificity(0, 1, 0);
            }
        }

        /**
         * 擬似クラス。kind は root / first-child / last-child / nth-child / not / is / where。
         * not / is / where は引数の複合セレクタ列を保持する。
         */
        record Pseudo(String kind, String argument, List<Complex> arguments) implements SimpleSelector {
            @Override
            public boolean matches(ElementImpl e) {
                return switch (kind) {
                    case "root" -> e.getParentNode() != null
                            && e.getParentNode().getNodeType() == Node.DOCUMENT_NODE;
                    case "first-child" -> previousElementSibling(e) == null;
                    case "last-child" -> nextElementSibling(e) == null;
                    case "nth-child" -> nthMatches(argument, elementIndex(e));
                    case "not" -> arguments.stream().noneMatch(c -> matchesComplex(e, c, c.compounds().size() - 1));
                    case "is", "where" -> arguments.stream().anyMatch(c -> matchesComplex(e, c, c.compounds().size() - 1));
                    default -> false;
                };
            }

            @Override
            public Specificity specificity() {
                return switch (kind) {
                    case "where" -> new Specificity(0, 0, 0);
                    case "not", "is" -> arguments.stream()
                            .map(Complex::specificity)
                            .max(Specificity::compareTo)
                            .orElse(new Specificity(0, 0, 0));
                    default -> new Specificity(0, 1, 0);
                };
            }
        }
    }

    record Compound(List<SimpleSelector> parts) {
        boolean matches(ElementImpl e) {
            for (SimpleSelector part : parts) {
                if (!part.matches(e)) return false;
            }
            return true;
        }

        Specificity specificity() {
            Specificity result = new Specificity(0, 0, 0);
            for (SimpleSelector part : parts) result = result.plus(part.specificity());
            return result;
        }
    }

    record Complex(List<Compound> compounds, List<Combinator> combinators) {
        Specificity specificity() {
            Specificity result = new Specificity(0, 0, 0);
            for (Compound compound : compounds) result = result.plus(compound.specificity());
            return result;
        }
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
        return matchingSpecificity(element).isPresent();
    }

    /** マッチした場合、そのセレクタリスト中で最大の詳細度を返す。 */
    public Optional<Specificity> matchingSpecificity(Element element) {
        if (!(element instanceof ElementImpl impl)) return Optional.empty();
        Specificity best = null;
        for (Complex complex : complexes) {
            if (matchesComplex(impl, complex, complex.compounds().size() - 1)) {
                Specificity specificity = complex.specificity();
                if (best == null || specificity.compareTo(best) > 0) best = specificity;
            }
        }
        return Optional.ofNullable(best);
    }

    static boolean matchesComplex(ElementImpl element, Complex complex, int index) {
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
            case ADJACENT_SIBLING -> previousElementSibling(element) instanceof ElementImpl prev
                    && matchesComplex(prev, complex, index - 1);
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

    static Node previousElementSibling(ElementImpl element) {
        Node node = element.getPreviousSibling();
        while (node != null && !(node instanceof Element)) {
            node = node.getPreviousSibling();
        }
        return node;
    }

    static Node nextElementSibling(ElementImpl element) {
        Node node = element.getNextSibling();
        while (node != null && !(node instanceof Element)) {
            node = node.getNextSibling();
        }
        return node;
    }

    /** 要素の兄弟要素内での 1 始まりの位置（:nth-child 用）。 */
    static int elementIndex(ElementImpl element) {
        int index = 1;
        Node node = previousElementSibling(element);
        while (node != null) {
            index++;
            node = previousElementSibling((ElementImpl) node);
        }
        return index;
    }

    /** an+b 記法の評価。 */
    static boolean nthMatches(String expression, int index) {
        if (expression == null) return false;
        String expr = expression.replaceAll("\\s+", "").toLowerCase(java.util.Locale.ROOT);
        if (expr.equals("odd")) return index % 2 == 1;
        if (expr.equals("even")) return index % 2 == 0;
        try {
            if (!expr.contains("n")) {
                return index == Integer.parseInt(expr);
            }
            int nPos = expr.indexOf('n');
            String aPart = expr.substring(0, nPos);
            String bPart = expr.substring(nPos + 1);
            int a = aPart.isEmpty() || aPart.equals("+") ? 1
                    : aPart.equals("-") ? -1 : Integer.parseInt(aPart);
            int b = bPart.isEmpty() ? 0 : Integer.parseInt(bPart);
            if (a == 0) return index == b;
            int diff = index - b;
            return diff % a == 0 && diff / a >= 0;
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Invalid :nth-child() argument: " + expression);
        }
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
                    parts.add(readPseudo());
                } else {
                    break;
                }
            }
            if (parts.isEmpty()) {
                throw new IllegalArgumentException("Empty compound selector in: " + source);
            }
            return new Compound(parts);
        }

        private SimpleSelector readPseudo() {
            pos++; // ':'
            if (!eof() && peek() == ':') {
                throw new IllegalArgumentException("Pseudo-elements are not supported yet: " + source);
            }
            String name = readIdentifier().toLowerCase(java.util.Locale.ROOT);
            String content = null;
            if (!eof() && peek() == '(') {
                content = readBalancedParens();
            }
            return switch (name) {
                case "root", "first-child", "last-child" -> {
                    if (content != null) {
                        throw new IllegalArgumentException(":" + name + " takes no argument");
                    }
                    yield new SimpleSelector.Pseudo(name, null, List.of());
                }
                case "nth-child" -> {
                    if (content == null) {
                        throw new IllegalArgumentException(":nth-child requires an argument");
                    }
                    yield new SimpleSelector.Pseudo(name, content, List.of());
                }
                case "not", "is", "where" -> {
                    if (content == null) {
                        throw new IllegalArgumentException(":" + name + " requires an argument");
                    }
                    List<Complex> args = new ArrayList<>();
                    for (String part : splitTopLevel(content)) {
                        args.add(new Parser(part.trim()).parseComplex());
                    }
                    yield new SimpleSelector.Pseudo(name, null, args);
                }
                default -> throw new IllegalArgumentException(
                        "Unsupported pseudo-class (Phase 3 scope): :" + name);
            };
        }

        private String readBalancedParens() {
            // 前提: 現在位置が '('
            int start = pos;
            int depth = 0;
            while (!eof()) {
                char c = source.charAt(pos);
                if (c == '(') depth++;
                else if (c == ')') {
                    depth--;
                    if (depth == 0) {
                        String content = source.substring(start + 1, pos);
                        pos++;
                        return content;
                    }
                }
                pos++;
            }
            throw new IllegalArgumentException("Unbalanced parentheses in selector: " + source);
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
                if (!eof()) pos++;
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
            while (!eof() && isCssWhitespace(source.charAt(pos))) {
                pos++;
                had = true;
            }
            return had;
        }

        /** CSS Syntax の whitespace（TAB / LF / FF / CR / SPACE のみ）。 */
        private boolean isCssWhitespace(char c) {
            return c == '\t' || c == '\n' || c == '\f' || c == '\r' || c == ' ';
        }

        private boolean eof() {
            return pos >= source.length();
        }

        private char peek() {
            return source.charAt(pos);
        }
    }
}
