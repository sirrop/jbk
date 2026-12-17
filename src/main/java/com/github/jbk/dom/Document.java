package com.github.jbk.dom;

/**
 * DOM の Document（仕様書 6.2）。実装は Phase 2。
 * HTML Parser が生成し、PageContext が保持する。
 */
public interface Document extends Node {

    Element getDocumentElement();

    /** フォーカス中の要素。なければ body（なければ documentElement）を返す（Step 6）。 */
    Element getActiveElement();

    Element createElement(String tagName);

    Text createTextNode(String data);

    Comment createComment(String data);

    DocumentFragment createDocumentFragment();

    Element getElementById(String id);

    NodeList getElementsByTagName(String tagName);

    Element querySelector(String selectors);

    java.util.List<Element> querySelectorAll(String selectors);
}
