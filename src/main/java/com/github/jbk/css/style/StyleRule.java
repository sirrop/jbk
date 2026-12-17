package com.github.jbk.css.style;

import java.util.List;

/** スタイルルール（セレクタ文字列 + 宣言列）。 */
public record StyleRule(String selectorText, List<CssDeclaration> declarations) {

    public StyleRule {
        declarations = declarations == null ? List.of() : List.copyOf(declarations);
    }
}
