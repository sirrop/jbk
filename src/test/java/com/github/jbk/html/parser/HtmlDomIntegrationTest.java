package com.github.jbk.html.parser;

import com.github.jbk.dom.DocumentImpl;
import com.github.jbk.dom.Element;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Integration Test（仕様書 15.2）:
 * HTML 解析 → DOM 生成 → DOM 変更 → シリアライズの一連の流れ。
 */
class HtmlDomIntegrationTest {

    @Test
    void parseModifySerialize() {
        DocumentImpl doc = new HtmlParser().parse(
                "<!DOCTYPE html><html><body><div id=\"app\"><p>Hello JBK</p></div></body></html>");

        Element app = doc.getElementById("app");
        Element added = doc.createElement("p");
        added.setTextContent("Added by DOM API");
        app.appendChild(added);

        assertEquals("<p>Hello JBK</p><p>Added by DOM API</p>", app.getInnerHTML());
        assertEquals(2, doc.querySelectorAll("#app > p").size());
    }

    @Test
    void pageLoadParsesDocument() throws Exception {
        // Runtime 経由のロードで PageContext に Document が生成されることは
        // Page の公開範囲外のため、ここでは Parser と DOM の結合のみを確認する。
        // （Runtime 統合は RuntimeTest のロード状態遷移で担保）
        DocumentImpl doc = new HtmlParser().parse("<p>integration</p>");
        assertEquals("integration", doc.querySelector("p").getTextContent());
    }
}
