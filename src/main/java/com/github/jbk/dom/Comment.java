package com.github.jbk.dom;

/** DOM の Comment ノード（仕様書 6.2）。実装は Phase 2。 */
public interface Comment extends Node {

    String getData();

    void setData(String data);
}
