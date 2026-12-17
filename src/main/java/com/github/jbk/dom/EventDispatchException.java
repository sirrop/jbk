package com.github.jbk.dom;

/**
 * イベント伝播中にリスナーが例外を投げた場合に、伝播完了後に送出される例外。
 * 伝播自体は止めない（ブラウザがリスナー例外を報告しつつ処理を続ける挙動に合わせる）。
 */
public class EventDispatchException extends RuntimeException {

    public EventDispatchException(String message, Throwable cause) {
        super(message, cause);
    }
}
