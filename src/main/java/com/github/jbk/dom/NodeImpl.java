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

    // ---- EventTarget（Phase 5） ----

    private record ListenerEntry(EventListener listener, boolean capture, boolean once) {
    }

    private final java.util.Map<String, List<ListenerEntry>> listeners = new java.util.HashMap<>();

    @Override
    public void addEventListener(String type, EventListener listener) {
        addEventListener(type, listener, false);
    }

    @Override
    public void addEventListener(String type, EventListener listener, boolean capture) {
        addListener(type, listener, capture, false);
    }

    @Override
    public void addOnceEventListener(String type, EventListener listener, boolean capture) {
        addListener(type, listener, capture, true);
    }

    private void addListener(String type, EventListener listener, boolean capture, boolean once) {
        java.util.Objects.requireNonNull(type, "type");
        java.util.Objects.requireNonNull(listener, "listener");
        var entries = listeners.computeIfAbsent(type, t -> new java.util.ArrayList<>());
        for (ListenerEntry entry : entries) {
            if (entry.listener() == listener && entry.capture() == capture) {
                return; // 同じ組の再登録は無視する
            }
        }
        entries.add(new ListenerEntry(listener, capture, once));
    }

    @Override
    public void removeEventListener(String type, EventListener listener) {
        removeEventListener(type, listener, false);
    }

    @Override
    public void removeEventListener(String type, EventListener listener, boolean capture) {
        var entries = listeners.get(type);
        if (entries != null) {
            entries.removeIf(e -> e.listener() == listener && e.capture() == capture);
        }
    }

    @Override
    public boolean dispatchEvent(Event event) {
        java.util.Objects.requireNonNull(event, "event");
        if (event.isDispatching()) {
            throw new IllegalStateException("Event is already being dispatched");
        }
        // 伝播経路: 対象から root（Document）まで
        List<NodeImpl> path = new ArrayList<>();
        for (NodeImpl node = this; node != null; node = node.parent) {
            path.add(node);
        }
        event.beginDispatch(this);
        RuntimeException firstFailure = null;
        try {
            // Capture: root → 対象の親
            for (int i = path.size() - 1; i >= 1 && !event.isStopPropagation(); i--) {
                firstFailure = path.get(i).invokeListeners(event, Event.CAPTURING_PHASE, true, firstFailure);
            }
            // Target: 対象の全リスナーを登録順に
            if (!event.isStopPropagation()) {
                firstFailure = invokeListeners(event, Event.AT_TARGET, null, firstFailure);
            }
            // Bubble: 対象の親 → root（bubbles の場合のみ）
            if (event.getBubbles()) {
                for (int i = 1; i < path.size() && !event.isStopPropagation(); i++) {
                    firstFailure = path.get(i).invokeListeners(event, Event.BUBBLING_PHASE, false, firstFailure);
                }
            }
        } finally {
            event.endDispatch();
        }
        if (firstFailure != null) {
            throw new EventDispatchException("Listener failed during dispatch of '" + event.getType() + "'", firstFailure);
        }
        return !event.isDefaultPrevented();
    }

    /**
     * このノードのリスナーを呼ぶ。captureFilter が null の場合は Target フェーズで、
     * capture リスナーを先に、続いて non-capture リスナーを登録順に呼ぶ（Issue #12、
     * レビュー判断による。現行 DOM Standard の登録順一律とは異なる）。
     * リスナーの例外は伝播を止めず、最初の失敗を保持して返す。
     */
    private RuntimeException invokeListeners(Event event, short phase, Boolean captureFilter,
                                             RuntimeException firstFailure) {
        var entries = listeners.get(event.getType());
        if (entries == null || entries.isEmpty()) return firstFailure;
        event.setCurrent(this, phase);
        // 呼び出し中の登録変更に備えてスナップショットを取る
        List<ListenerEntry> snapshot = List.copyOf(entries);
        List<ListenerEntry> ordered = new ArrayList<>(snapshot.size());
        if (captureFilter == null) {
            // Target フェーズ: capture → non-capture の順
            for (ListenerEntry entry : snapshot) if (entry.capture()) ordered.add(entry);
            for (ListenerEntry entry : snapshot) if (!entry.capture()) ordered.add(entry);
        } else {
            for (ListenerEntry entry : snapshot) {
                if (entry.capture() == captureFilter) ordered.add(entry);
            }
        }
        for (ListenerEntry entry : ordered) {
            if (event.isStopImmediatePropagation()) break;
            // dispatch 中に削除されたリスナーは実行しない（Issue #13）
            if (!entries.contains(entry)) continue;
            if (entry.once()) {
                entries.remove(entry);
            }
            try {
                entry.listener().handleEvent(event);
            } catch (RuntimeException e) {
                if (firstFailure == null) firstFailure = e;
            }
        }
        return firstFailure;
    }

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
     * DOM Standard の pre-insert アルゴリズムに沿って処理する。
     *
     * <ul>
     *   <li>reference が newChild 自身の場合は reference をその次の兄弟に読み替える
     *       （結果として insertBefore(node, node) は実質的に何もしない）</li>
     *   <li>移動時は子孫を含めて ownerDocument を引き継ぐ（adopt）</li>
     *   <li>Document への挿入は階層制約を検証する</li>
     * </ul>
     */
    public Node insertBefore(Node newChild, Node reference) {
        if (!(newChild instanceof NodeImpl impl)) {
            throw new IllegalArgumentException("Unsupported node implementation: " + newChild);
        }
        // 子を持てないノード（Text / Comment / DocumentType）への挿入は不可
        short selfType = getNodeType();
        if (selfType == TEXT_NODE || selfType == COMMENT_NODE || selfType == DOCUMENT_TYPE_NODE) {
            throw new IllegalStateException("This node cannot have children");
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
        // DOM Standard: reference が node 自身なら、その次の兄弟に読み替える
        if (reference == newChild) {
            reference = newChild.getNextSibling();
        }
        // DocumentFragment はその子をすべて移動する（DOM 標準）
        if (impl.getNodeType() == DOCUMENT_FRAGMENT_NODE) {
            List<Node> fragmentChildren = new ArrayList<>(impl.children);
            validateDocumentConstraints(fragmentChildren, reference);
            for (Node fragmentChild : fragmentChildren) {
                insertBefore(fragmentChild, reference);
            }
            return newChild;
        }
        validateDocumentConstraints(List.of(newChild), reference);
        // 既存の親から切り離す
        if (impl.parent != null) {
            impl.parent.removeChild(impl);
        }
        int index = reference == null ? children.size() : children.indexOf(reference);
        children.add(index, impl);
        impl.setParent(this);
        adoptSubtree(impl, resolveOwnerDocument());
        onMutation();
        return newChild;
    }

    /** ノードとその子孫すべての ownerDocument を設定する（DOM の adopt 相当）。 */
    private void adoptSubtree(NodeImpl node, DocumentImpl document) {
        node.setOwnerDocument(document);
        for (Node child : node.children) {
            adoptSubtree((NodeImpl) child, document);
        }
    }

    /**
     * Document への挿入時の階層制約（DOM Standard の validity 検査の部分実装）:
     * テキストは不可、要素は最大 1 つ、DocumentType は最大 1 つで要素より前。
     */
    private void validateDocumentConstraints(List<Node> nodesToInsert, Node reference) {
        if (!(this instanceof DocumentImpl)) return;
        for (Node node : nodesToInsert) {
            short type = node.getNodeType();
            if (type == TEXT_NODE || type == DOCUMENT_NODE) {
                throw new IllegalArgumentException("Cannot insert this node type into a Document");
            }
            if (type == ELEMENT_NODE) {
                for (Node existing : children) {
                    if (existing.getNodeType() == ELEMENT_NODE && existing != node) {
                        throw new IllegalArgumentException("Document already has a document element");
                    }
                }
            }
            if (type == DOCUMENT_TYPE_NODE) {
                for (Node existing : children) {
                    if (existing != node) {
                        if (existing.getNodeType() == DOCUMENT_TYPE_NODE) {
                            throw new IllegalArgumentException("Document already has a doctype");
                        }
                        if (existing.getNodeType() == ELEMENT_NODE
                                && (reference == null || children.indexOf(existing) < children.indexOf(reference))) {
                            throw new IllegalArgumentException("Doctype must precede the document element");
                        }
                    }
                }
            }
        }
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
        if (replacement == oldChild) {
            // 自分自身で置き換える場合は実質的に何もしない（DOM Standard の帰結）
            return oldChild;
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
