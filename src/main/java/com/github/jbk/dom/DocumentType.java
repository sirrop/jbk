package com.github.jbk.dom;

/** DOM の DocumentType（仕様書 6.2）。実装は Phase 2。 */
public interface DocumentType extends Node {

    String getName();

    String getPublicId();

    String getSystemId();
}
