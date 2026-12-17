package com.github.jbk.dom;

/**
 * Attr の実装（Phase 2）。
 * 属性は Element が内部で保持し、Attr はそのビューとして生成される。
 */
public final class AttrImpl extends NodeImpl implements Attr {

    private final String name;
    private String value;
    private final Element ownerElement;

    AttrImpl(DocumentImpl ownerDocument, String name, String value, Element ownerElement) {
        super(ownerDocument);
        this.name = name;
        this.value = value == null ? "" : value;
        this.ownerElement = ownerElement;
    }

    @Override
    public short getNodeType() {
        return ATTRIBUTE_NODE;
    }

    @Override
    public String getNodeName() {
        return name;
    }

    @Override
    public String getNodeValue() {
        return value;
    }

    @Override
    public String getName() {
        return name;
    }

    @Override
    public String getValue() {
        return value;
    }

    @Override
    public void setValue(String value) {
        this.value = value == null ? "" : value;
        if (ownerElement != null) {
            ownerElement.setAttribute(name, this.value);
        }
    }

    @Override
    public Element getOwnerElement() {
        return ownerElement;
    }
}
