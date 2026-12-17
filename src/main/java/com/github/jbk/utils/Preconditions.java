package com.github.jbk.utils;

import java.util.Objects;

/**
 * 汎用ユーティリティ（仕様書 10）。
 * utils は Web API の置き場ではなく、各モジュールから再利用できる
 * 汎用ユーティリティ群とする。
 */
public final class Preconditions {

    private Preconditions() {
    }

    public static <T> T checkNotNull(T value, String name) {
        return Objects.requireNonNull(value, name);
    }

    public static void checkArgument(boolean condition, String message) {
        if (!condition) {
            throw new IllegalArgumentException(message);
        }
    }

    public static void checkState(boolean condition, String message) {
        if (!condition) {
            throw new IllegalStateException(message);
        }
    }
}
