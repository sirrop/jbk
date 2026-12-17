package com.github.jbk.html.tokenizer;

import java.util.Map;

/**
 * HTML トークン（仕様書 6.1: Tokenization）。
 * HTML Living Standard のトークンモデルに沿った最小集合。
 */
public sealed interface Token {

    record Doctype(String name, String publicId, String systemId) implements Token {
    }

    record StartTag(String name, Map<String, String> attributes, boolean selfClosing) implements Token {
        public StartTag {
            attributes = attributes == null ? Map.of() : Map.copyOf(attributes);
        }
    }

    record EndTag(String name) implements Token {
    }

    record Characters(String data) implements Token {
    }

    record Comment(String data) implements Token {
    }

    record EndOfFile() implements Token {
    }
}
