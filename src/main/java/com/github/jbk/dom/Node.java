package com.github.jbk.dom;

/**
 * DOM の Node インターフェース（仕様書 6.2）。
 *
 * <p>Phase 0 で公開 API として設計を確定し、実装は Phase 2 で提供する。
 * DOM は単なるデータ構造ではなく、変更通知や CSS 再計算の基盤となるため、
 * 実装は変更を Rendering Pipeline へ伝達できる構造にすること。</p>
 */
public interface Node extends EventTarget {

    short ELEMENT_NODE = 1;
    short ATTRIBUTE_NODE = 2;
    short TEXT_NODE = 3;
    short COMMENT_NODE = 8;
    short DOCUMENT_NODE = 9;
    short DOCUMENT_TYPE_NODE = 10;
    short DOCUMENT_FRAGMENT_NODE = 11;

    short getNodeType();

    String getNodeName();

    String getNodeValue();

    Node getParentNode();

    NodeList getChildNodes();

    Node getFirstChild();

    Node getLastChild();

    Node getNextSibling();

    Node getPreviousSibling();

    /** このノードが属する Document。Document 自身の場合は null（DOM Standard）。 */
    Document getOwnerDocument();

    Node appendChild(Node child);

    /** reference の前に挿入する（reference が null なら末尾）。DOM Standard の insertBefore。 */
    Node insertBefore(Node newChild, Node reference);

    Node removeChild(Node child);

    Node replaceChild(Node replacement, Node oldChild);

    boolean hasChildNodes();

    /** このノード以下をテキストとして連結した値。 */
    String getTextContent();

    void setTextContent(String textContent);
}
