package com.github.jbk.dom;

import java.util.List;

/**
 * DOM の Element（仕様書 6.2）。実装は Phase 2。
 * 属性・Selector・innerHTML / textContent を段階的に実装する。
 */
public interface Element extends Node {

    String getTagName();

    String getAttribute(String name);

    void setAttribute(String name, String value);

    void removeAttribute(String name);

    boolean hasAttribute(String name);

    String getId();

    void setId(String id);

    String getClassName();

    void setClassName(String className);

    /** 子要素のみのリスト（Text 等は含まない）。 */
    List<Element> getChildren();

    /** この要素へフォーカスを移す（フォーカス可能な場合のみ、Step 6）。 */
    void focus();

    /** この要素がフォーカス中なら外す（Step 6）。 */
    void blur();

    Element querySelector(String selectors);

    List<Element> querySelectorAll(String selectors);

    String getInnerHTML();

    void setInnerHTML(String html);
}
