package com.github.jbk.dom;

/** Comment ノードの実装（Phase 2）。 */
public final class CommentImpl extends NodeImpl implements Comment {

    private String data;

    CommentImpl(DocumentImpl ownerDocument, String data) {
        super(ownerDocument);
        this.data = data == null ? "" : data;
    }

    @Override
    public short getNodeType() {
        return COMMENT_NODE;
    }

    @Override
    public String getNodeName() {
        return "#comment";
    }

    @Override
    public String getNodeValue() {
        return data;
    }

    @Override
    public String getData() {
        return data;
    }

    @Override
    public void setData(String data) {
        this.data = data == null ? "" : data;
        onMutation();
    }
}
