package com.github.jbk.css.style;

import java.util.List;

/**
 * スタイルシート。At-rule は内容を解釈せず保持だけする
 * （@media 等の条件評価は未対応であることを明示する）。
 */
public record Stylesheet(List<StyleRule> rules, List<AtRule> atRules) {

    public Stylesheet {
        rules = rules == null ? List.of() : List.copyOf(rules);
        atRules = atRules == null ? List.of() : List.copyOf(atRules);
    }

    public static Stylesheet empty() {
        return new Stylesheet(List.of(), List.of());
    }

    /** At-rule。content はブロックの中身（';' 終端の場合は null）。 */
    public record AtRule(String name, String prelude, String content) {
    }
}
