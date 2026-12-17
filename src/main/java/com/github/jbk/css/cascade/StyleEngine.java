package com.github.jbk.css.cascade;

import com.github.jbk.css.parser.CssParser;
import com.github.jbk.css.selector.Selector;
import com.github.jbk.css.style.ComputedStyle;
import com.github.jbk.css.style.CssDeclaration;
import com.github.jbk.css.style.CssProperties;
import com.github.jbk.css.style.StyleRule;
import com.github.jbk.css.style.Stylesheet;
import com.github.jbk.dom.Document;
import com.github.jbk.dom.Element;
import com.github.jbk.dom.ElementImpl;
import com.github.jbk.dom.Node;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * Cascade と Computed Style の計算（仕様書 7.4）。
 *
 * <p>責務は独立させる: パースは CssParser、セレクタマッチは Selector、
 * ここは Origin / Importance / Specificity / Source Order / Inheritance /
 * Initial Values の解決に専念する。レイアウトは行わない。</p>
 *
 * <p>優先順位（低→高）: UA normal &lt; author normal &lt; inline normal &lt;
 * author important &lt; inline important &lt; UA important。
 * 同順位では Specificity、次に Source Order で決める。</p>
 */
public final class StyleEngine {

    /** JBK の UA スタイルシート（簡略版。ブラウザの UA シートに相当）。 */
    public static final String UA_STYLESHEET = """
            html, body, div, p, section, article, aside, header, footer, main, nav,
            ul, ol, li, dl, dt, dd, table, thead, tbody, tfoot, tr, form, fieldset,
            blockquote, pre, h1, h2, h3, h4, h5, h6, figure, figcaption, address, hr
                { display: block; }
            td, th { display: table-cell; }
            head, title, meta, link, base, style, script, noscript { display: none; }
            body { margin: 8px; }
            p { margin-top: 1em; margin-bottom: 1em; }
            ul, ol { margin-top: 1em; margin-bottom: 1em; padding-left: 40px; }
            h1 { font-size: 2em; font-weight: bold; margin-top: 0.67em; margin-bottom: 0.67em; }
            h2 { font-size: 1.5em; font-weight: bold; margin-top: 0.83em; margin-bottom: 0.83em; }
            h3 { font-size: 1.17em; font-weight: bold; }
            b, strong { font-weight: bold; }
            em, i { font-style: italic; }
            a { color: #0000ee; }
            """;

    private record Candidate(CssDeclaration declaration, int tier,
                             Selector.Specificity specificity, long order) {
    }

    private final Stylesheet uaSheet;
    private final List<Stylesheet> authorSheets = new ArrayList<>();

    public StyleEngine() {
        this.uaSheet = CssParser.parse(UA_STYLESHEET);
    }

    /** 著者スタイルシートを追加する（追加順が Source Order になる）。 */
    public StyleEngine addAuthorStylesheet(String css) {
        authorSheets.add(CssParser.parse(css));
        return this;
    }

    /**
     * Document 内の style 要素を著者スタイルシートとして自動収集する。
     * 明示的に追加したシートの後に（文書順で）適用される。
     */
    public StyleResult compute(Document document) {
        List<Stylesheet> sheets = new ArrayList<>(authorSheets);
        collectStyleElements(document, sheets);

        Map<Element, ComputedStyle> styles = new IdentityHashMap<>();
        Element root = document.getDocumentElement();
        if (root != null) {
            computeElement(root, null, sheets, styles, new long[]{0});
        }
        return new StyleResult(styles);
    }

    private void collectStyleElements(Node node, List<Stylesheet> sheets) {
        if (node instanceof ElementImpl element) {
            if (element.getLocalName().equals("style")) {
                sheets.add(CssParser.parse(element.getTextContent()));
            }
        }
        var children = node.getChildNodes();
        for (int i = 0; i < children.getLength(); i++) {
            collectStyleElements(children.item(i), sheets);
        }
    }

    private void computeElement(Element element, ComputedStyle parentStyle,
                                List<Stylesheet> author, Map<Element, ComputedStyle> out,
                                long[] orderCounter) {
        Map<String, Candidate> winners = new HashMap<>();
        applySheet(uaSheet, element, false, winners, orderCounter);
        for (Stylesheet sheet : author) {
            applySheet(sheet, element, true, winners, orderCounter);
        }
        // inline style 属性
        if (element instanceof ElementImpl impl) {
            String inline = impl.getAttribute("style");
            if (inline != null && !inline.isBlank()) {
                for (CssDeclaration declaration : CssParser.parseDeclarations(inline)) {
                    for (CssDeclaration expanded : CssProperties.expand(declaration)) {
                        int tier = declaration.important() ? 4 : 2;
                        put(winners, new Candidate(expanded, tier,
                                new Selector.Specificity(0, 0, 0), orderCounter[0]++));
                    }
                }
            }
        }

        ComputedStyle computed = resolve(element, winners, parentStyle);
        out.put(element, computed);

        for (Element child : element.getChildren()) {
            computeElement(child, computed, author, out, orderCounter);
        }
    }

    private void applySheet(Stylesheet sheet, Element element, boolean authorOrigin,
                            Map<String, Candidate> winners, long[] orderCounter) {
        for (StyleRule rule : sheet.rules()) {
            Selector selector;
            try {
                selector = Selector.parse(rule.selectorText());
            } catch (IllegalArgumentException e) {
                continue; // 未対応セレクタのルールは読み飛ばす
            }
            var specificity = selector.matchingSpecificity(element);
            if (specificity.isEmpty()) continue;
            for (CssDeclaration declaration : rule.declarations()) {
                for (CssDeclaration expanded : CssProperties.expand(declaration)) {
                    int tier;
                    if (authorOrigin) tier = declaration.important() ? 3 : 1;
                    else tier = declaration.important() ? 5 : 0;
                    put(winners, new Candidate(expanded, tier, specificity.get(), orderCounter[0]++));
                }
            }
        }
    }

    private void put(Map<String, Candidate> winners, Candidate candidate) {
        Candidate current = winners.get(candidate.declaration().property());
        if (current == null || compare(candidate, current) >= 0) {
            winners.put(candidate.declaration().property(), candidate);
        }
    }

    private int compare(Candidate a, Candidate b) {
        if (a.tier() != b.tier()) return Integer.compare(a.tier(), b.tier());
        int bySpecificity = a.specificity().compareTo(b.specificity());
        if (bySpecificity != 0) return bySpecificity;
        return Long.compare(a.order(), b.order());
    }

    private ComputedStyle resolve(Element element, Map<String, Candidate> winners,
                                  ComputedStyle parentStyle) {
        Map<String, String> values = new HashMap<>();
        double parentFontSize = parentStyle != null ? parentStyle.fontSizePx() : 16.0;

        for (String property : CssProperties.knownProperties()) {
            Candidate winner = winners.get(property);
            String value;
            if (winner == null) {
                value = CssProperties.isInherited(property) && parentStyle != null
                        ? parentStyle.get(property)
                        : CssProperties.initialValue(property);
            } else {
                String declared = winner.declaration().value().trim();
                value = switch (declared.toLowerCase(java.util.Locale.ROOT)) {
                    case "inherit" -> parentStyle != null
                            ? parentStyle.get(property) : CssProperties.initialValue(property);
                    case "initial" -> CssProperties.initialValue(property);
                    case "unset" -> CssProperties.isInherited(property) && parentStyle != null
                            ? parentStyle.get(property) : CssProperties.initialValue(property);
                    default -> declared;
                };
            }
            values.put(property, value);
        }
        // 勝者がある未知プロパティも保持する（将来の拡張用）
        for (Candidate winner : winners.values()) {
            values.putIfAbsent(winner.declaration().property(), winner.declaration().value());
        }

        // font-size は computed 段階で px に解決する
        String fontSize = values.get("font-size");
        values.put("font-size", resolveFontSize(fontSize, parentFontSize) + "px");
        return new ComputedStyle(values);
    }

    private double resolveFontSize(String raw, double parentFontSize) {
        if (raw == null) return 16.0;
        String value = raw.trim().toLowerCase(java.util.Locale.ROOT);
        return switch (value) {
            case "xx-small" -> 9.0;
            case "x-small" -> 10.0;
            case "small" -> 13.0;
            case "medium" -> 16.0;
            case "large" -> 18.0;
            case "x-large" -> 24.0;
            case "xx-large" -> 32.0;
            default -> {
                ComputedStyle.Length length = ComputedStyle.parseLength(value);
                yield switch (length.unit()) {
                    case PX, NUMBER -> length.value();
                    case EM -> length.value() * parentFontSize;
                    case PERCENT -> length.value() / 100.0 * parentFontSize;
                    default -> 16.0;
                };
            }
        };
    }

    /** 計算結果。要素ごとの ComputedStyle を引く。 */
    public record StyleResult(Map<Element, ComputedStyle> styles) {

        public ComputedStyle get(Element element) {
            ComputedStyle style = styles.get(element);
            if (style != null) return style;
            // 未計算の要素には初期値のみのスタイルを返す
            return new ComputedStyle(Map.of());
        }
    }
}
