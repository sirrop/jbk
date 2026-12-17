package com.github.jbk.css.layout;

import com.github.jbk.css.style.ComputedStyle;
import com.github.jbk.dom.Element;

import java.util.ArrayList;
import java.util.List;

/**
 * レイアウト結果のボックス（仕様書 7.6）。
 *
 * <p>座標はビューポート左上を原点とする絶対座標で、
 * x / y / width / height は border box を表す。
 * Layout Engine は描画 API を直接呼ばない。描画は
 * rendering パッケージの Painter が DisplayList 化して行う。</p>
 */
public final class LayoutBox {

    public enum Kind {
        /** 要素のブロックボックス */
        BLOCK,
        /** テキストのラインボックス */
        TEXT_LINE
    }

    /**
     * スタイル付きテキストラン。TEXT_LINE は複数のランを持ち、
     * ランごとにスタイル（色・太字等）が保持される。
     *
     * @param x 行内での開始位置（絶対座標）
     */
    public record TextRun(String text, ComputedStyle style, double x, double width) {
    }

    private final Kind kind;
    private final Element element;
    private final String text;
    private final ComputedStyle style;
    private final List<LayoutBox> children = new ArrayList<>();
    private List<TextRun> runs = List.of();

    private double x;
    private double y;
    private double width;
    private double height;
    private double contentWidth;
    private double contentHeight;
    private double marginTop;
    private double marginBottom;
    private double marginLeft;
    private double marginRight;
    private double paddingTop;
    private double paddingLeft;
    private double borderTop;
    private double borderLeft;

    LayoutBox(Kind kind, Element element, String text, ComputedStyle style) {
        this.kind = kind;
        this.element = element;
        this.text = text;
        this.style = style;
    }

    public Kind getKind() {
        return kind;
    }

    /** 対応する要素。TEXT_LINE の場合は行を所有するブロック要素。 */
    public Element getElement() {
        return element;
    }

    /** TEXT_LINE の場合の行テキスト。 */
    public String getText() {
        return text;
    }

    /** TEXT_LINE の場合のスタイル付きラン列。 */
    public List<TextRun> getRuns() {
        return runs;
    }

    void setRuns(List<TextRun> runs) {
        this.runs = List.copyOf(runs);
    }

    public ComputedStyle getStyle() {
        return style;
    }

    public List<LayoutBox> getChildren() {
        return List.copyOf(children);
    }

    void addChild(LayoutBox child) {
        children.add(child);
    }

    public double getX() {
        return x;
    }

    public double getY() {
        return y;
    }

    /** border box の幅。 */
    public double getWidth() {
        return width;
    }

    /** border box の高さ。 */
    public double getHeight() {
        return height;
    }

    public double getContentWidth() {
        return contentWidth;
    }

    public double getContentHeight() {
        return contentHeight;
    }

    public double getMarginTop() {
        return marginTop;
    }

    public double getMarginBottom() {
        return marginBottom;
    }

    public double getMarginLeft() {
        return marginLeft;
    }

    public double getMarginRight() {
        return marginRight;
    }

    /** コンテンツボックスの左上 X（Painter / 絶対配置用）。 */
    public double getContentX() {
        return x + borderLeft + paddingLeft;
    }

    public double getPaddingTop() {
        return paddingTop;
    }

    public double getPaddingLeft() {
        return paddingLeft;
    }

    public double getBorderTop() {
        return borderTop;
    }

    public double getBorderLeft() {
        return borderLeft;
    }

    // ---- Layout Engine 専用の変更系 ----

    void setGeometry(double x, double y, double width, double height,
                     double contentWidth, double contentHeight) {
        this.x = x;
        this.y = y;
        this.width = width;
        this.height = height;
        this.contentWidth = contentWidth;
        this.contentHeight = contentHeight;
    }

    void setMargins(double top, double bottom, double left, double right) {
        this.marginTop = top;
        this.marginBottom = bottom;
        this.marginLeft = left;
        this.marginRight = right;
    }

    void setPaddingAndBorder(double paddingTop, double paddingLeft, double borderTop, double borderLeft) {
        this.paddingTop = paddingTop;
        this.paddingLeft = paddingLeft;
        this.borderTop = borderTop;
        this.borderLeft = borderLeft;
    }

    /** サブツリー全体を平行移動する（position: relative 用）。 */
    void shift(double dx, double dy) {
        this.x += dx;
        this.y += dy;
        for (LayoutBox child : children) {
            child.shift(dx, dy);
        }
    }

    @Override
    public String toString() {
        return kind + (element != null ? "<" + element.getTagName() + ">" : "")
                + " (" + x + "," + y + " " + width + "x" + height + ")"
                + (text != null ? " \"" + text + "\"" : "");
    }
}
