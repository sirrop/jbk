package com.github.jbk.css.style;

/** CSS 宣言（property: value [!important]）。 */
public record CssDeclaration(String property, String value, boolean important) {
}
