package com.github.jbk.html.parser;

import com.github.jbk.dom.Comment;
import com.github.jbk.dom.DocumentType;
import com.github.jbk.dom.ElementImpl;
import com.github.jbk.dom.Node;
import com.github.jbk.dom.Text;

import java.util.Map;

/**
 * DOM を HTML 文字列へシリアライズする（innerHTML の取得用）。
 * HTML Living Standard のシリアライズ規則の部分実装。
 */
public final class HtmlSerializer {

    private HtmlSerializer() {
    }

    public static String serializeChildren(Node parent) {
        StringBuilder sb = new StringBuilder();
        var children = parent.getChildNodes();
        for (int i = 0; i < children.getLength(); i++) {
            serialize(children.item(i), sb);
        }
        return sb.toString();
    }

    public static String serialize(Node node) {
        StringBuilder sb = new StringBuilder();
        serialize(node, sb);
        return sb.toString();
    }

    private static void serialize(Node node, StringBuilder sb) {
        switch (node.getNodeType()) {
            case Node.DOCUMENT_NODE -> {
                var children = node.getChildNodes();
                for (int i = 0; i < children.getLength(); i++) serialize(children.item(i), sb);
            }
            case Node.DOCUMENT_TYPE_NODE -> {
                DocumentType doctype = (DocumentType) node;
                sb.append("<!DOCTYPE ").append(doctype.getName()).append(">");
            }
            case Node.ELEMENT_NODE -> {
                ElementImpl element = (ElementImpl) node;
                String name = element.getLocalName();
                sb.append('<').append(name);
                for (Map.Entry<String, String> attr : element.attributes().entrySet()) {
                    sb.append(' ').append(attr.getKey()).append("=\"")
                            .append(escapeAttribute(attr.getValue())).append('"');
                }
                sb.append('>');
                if (!HtmlParser.isVoidElement(name)) {
                    boolean rawText = name.equals("script") || name.equals("style");
                    var children = node.getChildNodes();
                    for (int i = 0; i < children.getLength(); i++) {
                        Node child = children.item(i);
                        if (rawText && child instanceof Text text) {
                            sb.append(text.getData());
                        } else {
                            serialize(child, sb);
                        }
                    }
                    sb.append("</").append(name).append('>');
                }
            }
            case Node.TEXT_NODE -> sb.append(escapeText(((Text) node).getData()));
            case Node.COMMENT_NODE -> sb.append("<!--").append(((Comment) node).getData()).append("-->");
            case Node.DOCUMENT_FRAGMENT_NODE -> {
                var children = node.getChildNodes();
                for (int i = 0; i < children.getLength(); i++) serialize(children.item(i), sb);
            }
            default -> {
            }
        }
    }

    private static String escapeText(String text) {
        return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                .replace("\u00A0", "&nbsp;");
    }

    private static String escapeAttribute(String value) {
        return value.replace("&", "&amp;").replace("\"", "&quot;").replace("\u00A0", "&nbsp;");
    }
}
