package com.github.jbk.html.parser;

import com.github.jbk.dom.DocumentImpl;
import com.github.jbk.dom.Element;
import com.github.jbk.dom.ElementImpl;
import com.github.jbk.dom.Node;
import com.github.jbk.dom.TextImpl;
import com.github.jbk.html.tokenizer.HtmlTokenizer;
import com.github.jbk.html.tokenizer.Token;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * HTML パーサー（Tree Construction、仕様書 6.1）。
 *
 * <p>HTML Living Standard の Tree Construction を参考にした部分実装。
 * 単純な XML パーサーではなく、以下のエラー回復を行う:</p>
 * <ul>
 *   <li>html / head / body 要素の暗黙の生成</li>
 *   <li>Void Elements（br, img 等）は子を持たない</li>
 *   <li>p / li / dt / dd / tr / td 等の自動クローズ</li>
 *   <li>対応する開始タグのない終了タグは無視、入れ違いタグは
 *       対応する要素までスタックを戻す</li>
 *   <li>{@code </br>} は {@code <br>} として扱う（HTML 標準）</li>
 * </ul>
 *
 * <p>未対応の範囲（adoption agency、table の foster parenting、
 * テンプレート要素の細部等）は docs/WPT.md に明記する。
 * 対応範囲は WPT / html5lib-tests のケースで段階的に拡大する。</p>
 */
public final class HtmlParser {

    private static final Set<String> VOID_ELEMENTS = Set.of(
            "area", "base", "br", "col", "embed", "hr", "img", "input",
            "link", "meta", "param", "source", "track", "wbr");

    /** head に入る要素 */
    private static final Set<String> HEAD_ELEMENTS = Set.of(
            "title", "meta", "link", "base", "style", "script", "noscript", "template");

    /** 開始時に開いている p を閉じるブロック要素 */
    private static final Set<String> P_CLOSERS = Set.of(
            "address", "article", "aside", "blockquote", "div", "dl", "fieldset",
            "footer", "form", "h1", "h2", "h3", "h4", "h5", "h6", "header",
            "hr", "main", "nav", "ol", "p", "pre", "section", "table", "ul");

    public DocumentImpl parse(String html) {
        DocumentImpl document = new DocumentImpl();
        TreeBuilder builder = new TreeBuilder(document, null);
        builder.run(new HtmlTokenizer(html).tokenize());
        return document;
    }

    /**
     * フラグメント解析（innerHTML 用）。
     * contextElement の子として tokens を構築する。
     */
    public void parseFragment(String html, Element contextElement) {
        if (!(contextElement instanceof ElementImpl impl)) {
            throw new IllegalArgumentException("Unsupported element implementation");
        }
        DocumentImpl document = impl.getOwnerDocument();
        TreeBuilder builder = new TreeBuilder(document, impl);
        builder.run(new HtmlTokenizer(html).tokenize());
    }

    public static boolean isVoidElement(String localName) {
        return VOID_ELEMENTS.contains(localName);
    }

    // ---------------------------------------------------------------

    private static final class TreeBuilder {
        private final DocumentImpl document;
        private final Deque<ElementImpl> stack = new ArrayDeque<>();
        private final boolean fragment;
        private ElementImpl htmlElement;
        private ElementImpl headElement;
        private ElementImpl bodyElement;
        private boolean bodyStarted = false;

        TreeBuilder(DocumentImpl document, ElementImpl fragmentContext) {
            this.document = document;
            this.fragment = fragmentContext != null;
            if (fragment) {
                stack.push(fragmentContext);
                bodyStarted = true; // フラグメントは body 文脈として扱う
            }
        }

        void run(List<Token> tokens) {
            for (Token token : tokens) {
                if (token instanceof Token.Doctype doctype) {
                    if (!fragment) {
                        document.appendChild(document.createDocumentType(
                                doctype.name(), doctype.publicId(), doctype.systemId()));
                    }
                } else if (token instanceof Token.StartTag startTag) {
                    onStartTag(startTag);
                } else if (token instanceof Token.EndTag endTag) {
                    onEndTag(endTag.name());
                } else if (token instanceof Token.Characters characters) {
                    onCharacters(characters.data());
                } else if (token instanceof Token.Comment comment) {
                    onComment(comment.data());
                }
            }
            // EOF: 開いている要素はすべて閉じる（スタックを破棄するだけ）
            stack.clear();
        }

        // ---- 開始タグ ----

        private void onStartTag(Token.StartTag tag) {
            String name = tag.name();
            if (fragment) {
                insertElement(name, tag.attributes(), tag.selfClosing());
                return;
            }
            switch (name) {
                case "html" -> {
                    if (htmlElement == null) {
                        htmlElement = createAndAppend(document, name, tag.attributes());
                        stack.push(htmlElement);
                    }
                }
                case "head" -> {
                    ensureHtml();
                    if (headElement == null && !bodyStarted) {
                        headElement = createAndAppend(htmlElement, name, tag.attributes());
                        stack.push(headElement);
                    }
                }
                case "body" -> {
                    startBody(tag.attributes());
                }
                default -> {
                    if (!bodyStarted && HEAD_ELEMENTS.contains(name)) {
                        ensureHead();
                        insertElement(name, tag.attributes(), tag.selfClosing());
                    } else {
                        if (!bodyStarted) startBody(Map.of());
                        insertElement(name, tag.attributes(), tag.selfClosing());
                    }
                }
            }
        }

        private void insertElement(String name, Map<String, String> attributes, boolean selfClosing) {
            autoClose(name);
            ElementImpl parent = stack.peek();
            ElementImpl element = createAndAppend(parent, name, attributes);
            // HTML 名前空間の要素では自己終了スラッシュは無視される
            // （<div/> は div を閉じない。HTML Living Standard の規則）。
            // foreign content は未対応のため、この扱いを全要素に適用する。
            // selfClosing 引数は将来の foreign content 対応のために残している。
            if (!VOID_ELEMENTS.contains(name)) {
                stack.push(element);
            }
        }

        /** p / li 等の自動クローズ（部分実装）。 */
        private void autoClose(String newTag) {
            if (P_CLOSERS.contains(newTag)) closeIfOpen("p");
            switch (newTag) {
                case "li" -> closeIfOpen("li");
                case "dt", "dd" -> {
                    closeIfOpen("dt");
                    closeIfOpen("dd");
                }
                case "tr" -> {
                    closeIfOpen("td");
                    closeIfOpen("th");
                    closeIfOpen("tr");
                }
                case "td", "th" -> {
                    closeIfOpen("td");
                    closeIfOpen("th");
                }
                case "option" -> closeIfOpen("option");
                case "thead", "tbody", "tfoot" -> {
                    closeIfOpen("td");
                    closeIfOpen("th");
                    closeIfOpen("tr");
                }
                default -> {
                }
            }
        }

        private void closeIfOpen(String name) {
            boolean found = false;
            for (ElementImpl element : stack) {
                if (element.getLocalName().equals(name)) {
                    found = true;
                    break;
                }
                // スコープの境界を越えて閉じない（簡易境界）
                if (element.getLocalName().equals("body") || element.getLocalName().equals("html")) {
                    break;
                }
            }
            if (!found) return;
            while (!stack.isEmpty()) {
                if (stack.pop().getLocalName().equals(name)) break;
            }
        }

        // ---- 終了タグ ----

        private void onEndTag(String name) {
            if (name.equals("br")) {
                // </br> は <br> として扱う（HTML 標準）
                onStartTag(new Token.StartTag("br", Map.of(), false));
                return;
            }
            if (!fragment && (name.equals("body") || name.equals("html"))) {
                // 残りの内容は body に入るため、スタックは body まで戻す
                while (!stack.isEmpty() && stack.peek() != bodyElement
                        && stack.peek() != htmlElement) {
                    stack.pop();
                }
                return;
            }
            if (!fragment && name.equals("head")) {
                if (headElement != null) {
                    while (!stack.isEmpty() && stack.peek() != headElement) stack.pop();
                    if (!stack.isEmpty()) stack.pop();
                }
                return;
            }
            // 対応する開き要素までスタックを戻す。なければ無視（エラー回復）
            boolean found = false;
            for (ElementImpl element : stack) {
                if (element.getLocalName().equals(name)) {
                    found = true;
                    break;
                }
            }
            if (!found) return;
            while (!stack.isEmpty()) {
                if (stack.pop().getLocalName().equals(name)) break;
            }
        }

        // ---- テキスト / コメント ----

        private void onCharacters(String data) {
            if (data.isEmpty()) return;
            if (!fragment && !bodyStarted) {
                ElementImpl current = stack.peek();
                boolean inHeadContent = current != null && current != htmlElement
                        && current != headElement;
                if (inHeadContent) {
                    appendText(current, data);
                    return;
                }
                if (data.isBlank()) {
                    // html / head の前後の空白は無視（簡略化）
                    return;
                }
                startBody(Map.of());
            }
            appendText(stack.peek(), data);
        }

        private void appendText(ElementImpl parent, String data) {
            if (parent == null) return;
            Node last = parent.getLastChild();
            if (last instanceof TextImpl text) {
                text.setData(text.getData() + data);
            } else {
                parent.appendChild(document.createTextNode(data));
            }
        }

        private void onComment(String data) {
            Node parent = stack.peek();
            if (parent == null && !fragment) parent = document;
            if (parent != null) {
                parent.appendChild(document.createComment(data));
            }
        }

        // ---- 構造の暗黙生成 ----

        private void ensureHtml() {
            if (htmlElement == null) {
                htmlElement = createAndAppend(document, "html", Map.of());
                stack.push(htmlElement);
            }
        }

        private void ensureHead() {
            ensureHtml();
            if (headElement == null) {
                headElement = createAndAppend(htmlElement, "head", Map.of());
                stack.push(headElement);
            }
        }

        private void startBody(Map<String, String> attributes) {
            if (bodyStarted) return;
            ensureHtml();
            if (headElement == null) {
                headElement = createAndAppend(htmlElement, "head", Map.of());
            }
            // head が開いていれば閉じる
            while (!stack.isEmpty() && stack.peek() != htmlElement) {
                stack.pop();
            }
            bodyElement = createAndAppend(htmlElement, "body", attributes);
            stack.push(bodyElement);
            bodyStarted = true;
        }

        private ElementImpl createAndAppend(Node parent, String name, Map<String, String> attributes) {
            ElementImpl element = (ElementImpl) document.createElement(name);
            attributes.forEach(element::setAttribute);
            parent.appendChild(element);
            return element;
        }
    }
}
