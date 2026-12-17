package com.github.jbk.dom;

import java.util.ArrayList;
import java.util.List;

/**
 * Node の共通実装（Phase 2）。
 * 子ノードの保持、親子関係の付け替え、textContent の連結を担う。
 *
 * <p>DOM の変更通知（Rendering Pipeline への伝達）は、
 * Phase 3 の Style Invalidation とあわせて接続する。
 * 現時点では変更フック {@link #onMutation()} の枠だけを用意する。</p>
 */
public abstract class NodeImpl implements Node {

    private NodeImpl parent;
    private final List<Node> children = new ArrayList<>();
    private DocumentImpl ownerDocument;

    protected NodeImpl(DocumentImpl ownerDocument) {
        this.ownerDocument = ownerDocument;
    }

    public DocumentImpl getOwnerDocument() {
        return ownerDocument;
    }

    void setOwnerDocument(DocumentImpl ownerDocument) {
        this.ownerDocument = ownerDocument;
    }

    /** 内部の子リスト（ライブ）。DOM 実装内部でのみ使う。 */
    public List<Node> childList() {
        return children;
    }

    @Override
    public Node getParentNode() {
        return parent;
    }

    void setParent(NodeImpl parent) {
        this.parent = parent;
    }

    @Override
    public NodeList getChildNodes() {
        return new NodeList() {
            @Override
            public Node item(int index) {
                return index >= 0 && index < children.size() ? children.get(index) : null;
            }

            @Override
            public int getLength() {
                return children.size();
            }
        };
    }

    @Override
    public Node getFirstChild() {
        return children.isEmpty() ? null : children.get(0);
    }

    @Override
    public Node getLastChild() {
        return children.isEmpty() ? null : children.get(children.size() - 1);
    }

    @Override
    public Node getNextSibling() {
        if (parent == null) return null;
        int i = parent.children.indexOf(this);
        return i >= 0 && i + 1 < parent.children.size() ? parent.children.get(i + 1) : null;
    }

    @Override
    public Node getPreviousSibling() {
        if (parent == null) return null;
        int i = parent.children.indexOf(this);
        return i > 0 ? parent.children.get(i - 1) : null;
    }

    @Override
    public boolean hasChildNodes() {
        return !children.isEmpty();
    }

    @Override
    public Node appendChild(Node child) {
        return insertBefore(child, null);
    }

    /**
     * reference の前に child を挿入する（reference が null なら末尾）。
     * DOM 標準の appendChild / insertBefore の中核処理。
     */
    public Node insertBefore(Node newChild, Node reference) {
        if (!(newChild instanceof NodeImpl impl)) {
            throw new IllegalArgumentException("Unsupported node implementation: " + newChild);
        }
        // 循環防止: 自分自身や祖先は挿入できない
        for (NodeImpl p = this; p != null; p = p.parent) {
            if (p == impl) {
                throw new IllegalArgumentException("Cannot insert a node into itself or its descendant");
            }
        }
        if (reference != null && !children.contains(reference)) {
            throw new IllegalArgumentException("Reference node is not a child of this node");
        }
        // DocumentFragment はその子をすべて移動する（DOM 標準）
        if (impl.getNodeType() == DOCUMENT_FRAGMENT_NODE) {
            List<Node> fragmentChildren = new ArrayList<>(impl.children);
            for (Node fragmentChild : fragmentChildren) {
                insertBefore(fragmentChild, reference);
            }
            return newChild;
        }
        // 既存の親から切り離す
        if (impl.parent != null) {
            impl.parent.removeChild(impl);
        }
        int index = reference == null ? children.size() : children.indexOf(reference);
        children.add(index, impl);
        impl.setParent(this);
        impl.setOwnerDocument(resolveOwnerDocument());
        onMutation();
        return newChild;
    }

    @Override
    public Node removeChild(Node child) {
        if (!children.remove(child)) {
            throw new IllegalArgumentException("Node is not a child of this node");
        }
        ((NodeImpl) child).setParent(null);
        onMutation();
        return child;
    }

    @Override
    public Node replaceChild(Node replacement, Node oldChild) {
        if (!children.contains(oldChild)) {
            throw new IllegalArgumentException("Old node is not a child of this node");
        }
        insertBefore(replacement, oldChild);
        removeChild(oldChild);
        return oldChild;
    }

    private DocumentImpl resolveOwnerDocument() {
        if (this instanceof DocumentImpl doc) return doc;
        return ownerDocument;
    }

    @Override
    public String getTextContent() {
        if (this instanceof TextImpl text) return text.getData();
        if (this instanceof CommentImpl comment) return comment.getData();
        StringBuilder sb = new StringBuilder();
        for (Node child : children) {
            String part = child.getTextContent();
            if (part != null) sb.append(part);
        }
        return sb.toString();
    }

    @Override
    public void setTextContent(String textContent) {
        if (this instanceof TextImpl text) {
            text.setData(textContent == null ? "" : textContent);
            return;
        }
        if (this instanceof CommentImpl comment) {
            comment.setData(textContent == null ? "" : textContent);
            return;
        }
        if (getNodeType() == DOCUMENT_NODE || getNodeType() == DOCUMENT_TYPE_NODE) {
            return; // DOM 標準: Document / DocumentType では何もしない
        }
        for (Node child : new ArrayList<>(children)) {
            removeChild(child);
        }
        if (textContent != null && !textContent.isEmpty()) {
            DocumentImpl doc = resolveOwnerDocument();
            if (doc != null) {
                appendChild(doc.createTextNode(textContent));
            }
        }
    }

    /** DOM 変更時のフック。Phase 3 で Invalidation 通知に接続する。 */
    protected void onMutation() {
    }
}
