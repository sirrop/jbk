package com.github.jbk.dom;

/** DocumentType の実装（Phase 2）。 */
public final class DocumentTypeImpl extends NodeImpl implements DocumentType {

    private final String name;
    private final String publicId;
    private final String systemId;

    DocumentTypeImpl(DocumentImpl ownerDocument, String name, String publicId, String systemId) {
        super(ownerDocument);
        this.name = name == null ? "" : name;
        this.publicId = publicId == null ? "" : publicId;
        this.systemId = systemId == null ? "" : systemId;
    }

    @Override
    public short getNodeType() {
        return DOCUMENT_TYPE_NODE;
    }

    @Override
    public String getNodeName() {
        return name;
    }

    @Override
    public String getNodeValue() {
        return null;
    }

    @Override
    public String getName() {
        return name;
    }

    @Override
    public String getPublicId() {
        return publicId;
    }

    @Override
    public String getSystemId() {
        return systemId;
    }
}
