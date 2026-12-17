package com.github.jbk.dom;

/** DOM の Text ノード（仕様書 6.2）。実装は Phase 2。 */
public interface Text extends Node {

    String getData();

    void setData(String data);

    int getLength();
}
