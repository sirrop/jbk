package com.github.jbk.dom;

/** Text ノードの実装（Phase 2）。 */
public final class TextImpl extends NodeImpl implements Text {

    private String data;

    TextImpl(DocumentImpl ownerDocument, String data) {
        super(ownerDocument);
        this.data = data == null ? "" : data;
    }

    @Override
    public short getNodeType() {
        return TEXT_NODE;
    }

    @Override
    public String getNodeName() {
        return "#text";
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

    @Override
    public int getLength() {
        return data.length();
    }
}
