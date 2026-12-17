package com.github.jbk.javascript;

import com.github.jbk.core.PageContext;

/**
 * JavaScriptEngine のファクトリ（仕様書 8.2）。
 * Runtime は DI されたこのファクトリを通じて Page ごとにエンジンを生成する。
 */
@FunctionalInterface
public interface JavaScriptEngineFactory {

    JavaScriptEngine create();

    /**
     * JavaScript エンジンが未設定であることを表すファクトリ。
     * 生成されるエンジンの evaluate / execute は
     * {@link UnsupportedOperationException} を投げる。
     * GraalJS アダプタは Phase 4 で提供する。
     */
    JavaScriptEngineFactory UNAVAILABLE = () -> new JavaScriptEngine() {
        @Override
        public void initialize(PageContext context) {
            // Realm は存在しないため何もしない
        }

        @Override
        public boolean isAvailable() {
            return false;
        }

        @Override
        public Object evaluate(String source) {
            throw new UnsupportedOperationException(
                    "JavaScript engine is not configured. Provide a JavaScriptEngineFactory (Phase 4: GraalJS adapter).");
        }

        @Override
        public void execute(String source) {
            throw new UnsupportedOperationException(
                    "JavaScript engine is not configured. Provide a JavaScriptEngineFactory (Phase 4: GraalJS adapter).");
        }

        @Override
        public void close() {
        }
    };
}
