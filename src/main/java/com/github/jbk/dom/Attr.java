package com.github.jbk.dom;

/** DOM の Attr（属性）ノード（仕様書 6.2）。実装は Phase 2。 */
public interface Attr extends Node {

    String getName();

    String getValue();

    void setValue(String value);

    Element getOwnerElement();
}
