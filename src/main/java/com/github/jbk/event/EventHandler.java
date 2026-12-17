package com.github.jbk.event;

/**
 * Runtime スレッド上でイベントを受け取るハンドラ。
 * Host は RuntimeConfiguration 経由で登録する。
 */
@FunctionalInterface
public interface EventHandler {

    void handle(Event event);
}
