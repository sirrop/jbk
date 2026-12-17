package com.github.jbk.dom;

/** DocumentFragment の実装（Phase 2）。 */
public final class DocumentFragmentImpl extends NodeImpl implements DocumentFragment {

    DocumentFragmentImpl(DocumentImpl ownerDocument) {
        super(ownerDocument);
    }

    @Override
    public short getNodeType() {
        return DOCUMENT_FRAGMENT_NODE;
    }

    @Override
    public String getNodeName() {
        return "#document-fragment";
    }

    @Override
    public String getNodeValue() {
        return null;
    }
}
