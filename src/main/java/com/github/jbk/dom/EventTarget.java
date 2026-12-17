package com.github.jbk.dom;

/**
 * DOM EventTarget（Phase 5、DOM Standard の部分実装）。
 *
 * <p>リスナーは (type, listener, capture) の組で識別される。
 * 同じ組の再登録は無視される。</p>
 */
public interface EventTarget {

    /** bubble 側リスナーとして登録する。 */
    void addEventListener(String type, EventListener listener);

    void addEventListener(String type, EventListener listener, boolean capture);

    /** 1 回だけ呼ばれるリスナーとして登録する。 */
    void addOnceEventListener(String type, EventListener listener, boolean capture);

    void removeEventListener(String type, EventListener listener);

    void removeEventListener(String type, EventListener listener, boolean capture);

    /**
     * イベントを伝播させる。
     *
     * @return preventDefault されなかった場合は true（DOM Standard の戻り値）
     */
    boolean dispatchEvent(Event event);
}
