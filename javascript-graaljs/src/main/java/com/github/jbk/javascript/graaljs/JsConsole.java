package com.github.jbk.javascript.graaljs;

import org.graalvm.polyglot.HostAccess;
import org.graalvm.polyglot.Value;

import java.util.function.Consumer;

/** console オブジェクトのバインディング。出力先はファクトリに注入されたリスナー。 */
public final class JsConsole {

    private final GraalJavaScriptEngine engine;
    private final Consumer<String> listener;

    JsConsole(GraalJavaScriptEngine engine, Consumer<String> listener) {
        this.engine = engine;
        this.listener = listener;
    }

    @HostAccess.Export
    public void log(Object... args) {
        emit("log", args);
    }

    @HostAccess.Export
    public void info(Object... args) {
        emit("info", args);
    }

    @HostAccess.Export
    public void warn(Object... args) {
        emit("warn", args);
    }

    @HostAccess.Export
    public void error(Object... args) {
        emit("error", args);
    }

    private void emit(String level, Object... args) {
        engine.checkRealmOpen();
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < args.length; i++) {
            if (i > 0) sb.append(' ');
            sb.append(stringify(args[i]));
        }
        listener.accept(level + ": " + sb);
    }

    private String stringify(Object arg) {
        if (arg == null) return "null";
        if (arg instanceof Value value) {
            if (value.isNull()) return "null";
            if (value.isString()) return value.asString();
            return value.toString();
        }
        return String.valueOf(arg);
    }
}
