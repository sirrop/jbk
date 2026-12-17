package com.github.jbk.dom;

/** DOM の NodeList（仕様書 6.2）。実装は Phase 2。 */
public interface NodeList {

    Node item(int index);

    int getLength();
}
