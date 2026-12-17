package com.github.jbk.css.layout;

import com.github.jbk.css.cascade.StyleEngine;
import com.github.jbk.css.style.ComputedStyle;
import com.github.jbk.dom.Document;
import com.github.jbk.dom.Element;
import com.github.jbk.dom.ElementImpl;
import com.github.jbk.dom.Node;
import com.github.jbk.dom.Text;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * レイアウトエンジン（仕様書 7.6）。Phase 3 の MVP 実装。
 *
 * <p>対応範囲:</p>
 * <ul>
 *   <li>Block Formatting（縦積み、幅・高さ、マージン相殺は兄弟間）</li>
 *   <li>Inline Formatting の基本（テキストの単語ラップ、行ボックス生成）</li>
 *   <li>inline-block はブロックとして配置する（簡略化）</li>
 *   <li>Positioning: static / relative / absolute / fixed の基本
 *       （絶対配置の包含ブロックは配置済み祖先のパディングボックス、
 *        なければビューポート）</li>
 *   <li>box-sizing: content-box / border-box</li>
 * </ul>
 *
 * <p>未対応: Flexbox / Grid（Phase 6）、float、表レイアウトの本格対応
 * （table-cell はブロックとして扱う）、親子間のマージン相殺。
 * 対応範囲は conformance/wpt-manifest.yaml に明示する。</p>
 *
 * <p>レイアウト計算は描画 API を直接呼ばない（仕様書 7.6）。
 * 結果は {@link LayoutBox} ツリーとして返し、Paint は別工程が行う。</p>
 */
public final class BlockLayout {

    private final StyleEngine.StyleResult styles;
    private final com.github.jbk.rendering.TextMeasurer textMeasurer;
    private final Map<Element, LayoutBox> boxesByElement = new IdentityHashMap<>();
    private double viewportWidth;
    private double viewportHeight;

    private BlockLayout(StyleEngine.StyleResult styles,
                        com.github.jbk.rendering.TextMeasurer textMeasurer) {
        this.styles = styles;
        this.textMeasurer = textMeasurer;
    }

    /** Document 全体をレイアウトし、html 要素のボックスを返す（近似計測）。 */
    public static LayoutBox layout(Document document, StyleEngine.StyleResult styles,
                                   double viewportWidth, double viewportHeight) {
        return layout(document, styles, viewportWidth, viewportHeight,
                com.github.jbk.rendering.TextMeasurer.APPROXIMATE);
    }

    /**
     * Document 全体をレイアウトする。テキスト計測は引数の TextMeasurer に従い、
     * 描画側も同じ計測基準を使うこと（フォントメトリクスの整合性）。
     */
    public static LayoutBox layout(Document document, StyleEngine.StyleResult styles,
                                   double viewportWidth, double viewportHeight,
                                   com.github.jbk.rendering.TextMeasurer textMeasurer) {
        Element root = document.getDocumentElement();
        if (root == null) return null;
        BlockLayout engine = new BlockLayout(styles, textMeasurer);
        engine.viewportWidth = viewportWidth;
        engine.viewportHeight = viewportHeight;
        return engine.layoutBlockElement((ElementImpl) root, 0, 0, viewportWidth, viewportHeight);
    }

    // ---------------------------------------------------------------
    // ブロックレイアウト
    // ---------------------------------------------------------------

    private record Edges(double top, double right, double bottom, double left) {
    }

    private Edges marginsOf(ComputedStyle style, double containingWidth) {
        return new Edges(
                style.resolveLengthPxOr("margin-top", containingWidth, 0),
                style.resolveLengthPxOr("margin-right", containingWidth, 0),
                style.resolveLengthPxOr("margin-bottom", containingWidth, 0),
                style.resolveLengthPxOr("margin-left", containingWidth, 0));
    }

    private Edges paddingsOf(ComputedStyle style, double containingWidth) {
        return new Edges(
                style.resolveLengthPxOr("padding-top", containingWidth, 0),
                style.resolveLengthPxOr("padding-right", containingWidth, 0),
                style.resolveLengthPxOr("padding-bottom", containingWidth, 0),
                style.resolveLengthPxOr("padding-left", containingWidth, 0));
    }

    private Edges bordersOf(ComputedStyle style, double containingWidth) {
        String borderStyle = style.get("border-style");
        if (borderStyle.equals("none") || borderStyle.equals("hidden")) {
            return new Edges(0, 0, 0, 0);
        }
        return new Edges(
                style.resolveLengthPxOr("border-top-width", containingWidth, 0),
                style.resolveLengthPxOr("border-right-width", containingWidth, 0),
                style.resolveLengthPxOr("border-bottom-width", containingWidth, 0),
                style.resolveLengthPxOr("border-left-width", containingWidth, 0));
    }

    /**
     * ブロック要素を (marginOriginX, borderBoxY) を基準にレイアウトする。
     * borderBoxY は呼び出し側がマージン相殺を済ませた後の border box 上端。
     */
    private LayoutBox layoutBlockElement(ElementImpl element, double marginOriginX, double borderBoxY,
                                         double containingWidth, double containingHeight) {
        ComputedStyle style = styles.get(element);
        Edges margins = marginsOf(style, containingWidth);
        Edges paddings = paddingsOf(style, containingWidth);
        Edges borders = bordersOf(style, containingWidth);
        boolean borderBox = style.get("box-sizing").equals("border-box");

        double marginLeft = margins.left();
        double marginRight = margins.right();
        Double specifiedWidth = style.resolveLengthPx("width", containingWidth);
        double borderBoxWidth;
        double contentWidth;
        if (specifiedWidth != null) {
            if (borderBox) {
                borderBoxWidth = specifiedWidth;
                contentWidth = Math.max(0, borderBoxWidth - paddings.left() - paddings.right()
                        - borders.left() - borders.right());
            } else {
                contentWidth = specifiedWidth;
                borderBoxWidth = contentWidth + paddings.left() + paddings.right()
                        + borders.left() + borders.right();
            }
            // auto マージンは余りを吸収する（両方 auto なら中央寄せ）
            boolean leftAuto = isAuto(style, "margin-left");
            boolean rightAuto = isAuto(style, "margin-right");
            double leftover = containingWidth - borderBoxWidth
                    - (leftAuto ? 0 : marginLeft) - (rightAuto ? 0 : marginRight);
            if (leftAuto && rightAuto) {
                marginLeft = marginRight = Math.max(0, leftover / 2);
            } else if (leftAuto) {
                marginLeft = Math.max(0, leftover);
            } else if (rightAuto) {
                marginRight = Math.max(0, leftover);
            }
        } else {
            borderBoxWidth = Math.max(0, containingWidth - marginLeft - marginRight);
            contentWidth = Math.max(0, borderBoxWidth - paddings.left() - paddings.right()
                    - borders.left() - borders.right());
        }
        // min-width / max-width（border box 基準の簡易適用）
        Double maxWidth = style.resolveLengthPx("max-width", containingWidth);
        Double minWidth = style.resolveLengthPx("min-width", containingWidth);
        if (maxWidth != null && borderBoxWidth > maxWidth) borderBoxWidth = maxWidth;
        if (minWidth != null && borderBoxWidth < minWidth) borderBoxWidth = minWidth;
        if (specifiedWidth != null || maxWidth != null || minWidth != null) {
            contentWidth = Math.max(0, borderBoxWidth - paddings.left() - paddings.right()
                    - borders.left() - borders.right());
        }

        double x = marginOriginX + marginLeft;
        double contentX = x + borders.left() + paddings.left();
        double contentY = borderBoxY + borders.top() + paddings.top();

        LayoutBox box = new LayoutBox(LayoutBox.Kind.BLOCK, element, null, style);
        box.setMargins(margins.top(), margins.bottom(), marginLeft, marginRight);
        box.setPaddingAndBorder(paddings.top(), paddings.left(), borders.top(), borders.left());
        // 高さは子を配置してから確定する。座標だけ先に置く（絶対配置の参照用）
        box.setGeometry(x, borderBoxY, borderBoxWidth, 0, contentWidth, 0);
        boxesByElement.put(element, box);

        Double specifiedHeight = resolveHeight(style, containingHeight);
        double childContainingHeight = specifiedHeight == null ? Double.NaN
                : (borderBox ? Math.max(0, specifiedHeight - paddings.top() - paddings.bottom()
                        - borders.top() - borders.bottom()) : specifiedHeight);

        double contentHeight = layoutChildren(element, box, contentX, contentY,
                contentWidth, childContainingHeight);

        double borderBoxHeight;
        if (specifiedHeight != null) {
            borderBoxHeight = borderBox ? specifiedHeight
                    : specifiedHeight + paddings.top() + paddings.bottom()
                    + borders.top() + borders.bottom();
            contentHeight = Math.max(0, borderBoxHeight - paddings.top() - paddings.bottom()
                    - borders.top() - borders.bottom());
        } else {
            borderBoxHeight = contentHeight + paddings.top() + paddings.bottom()
                    + borders.top() + borders.bottom();
        }
        box.setGeometry(x, borderBoxY, borderBoxWidth, borderBoxHeight, contentWidth, contentHeight);

        // position: relative は通常配置の後にずらす
        if (style.position().equals("relative")) {
            double dx = style.resolveLengthPxOr("left", containingWidth, 0)
                    - style.resolveLengthPxOr("right", containingWidth, 0);
            double dy = style.resolveLengthPxOr("top", containingHeight, 0)
                    - style.resolveLengthPxOr("bottom", containingHeight, 0);
            if (dx != 0 || dy != 0) box.shift(dx, dy);
        }
        return box;
    }

    private Double resolveHeight(ComputedStyle style, double containingHeight) {
        ComputedStyle.Length length = ComputedStyle.parseLength(style.get("height"));
        if (length.isAuto()) return null;
        if (length.unit() == ComputedStyle.LengthUnit.PERCENT) {
            if (Double.isNaN(containingHeight)) return null;
            return length.value() / 100.0 * containingHeight;
        }
        return style.resolveLengthPx("height", containingHeight);
    }

    private boolean isAuto(ComputedStyle style, String property) {
        return ComputedStyle.parseLength(style.get(property)).isAuto()
                && style.get(property).trim().equalsIgnoreCase("auto");
    }

    // ---------------------------------------------------------------
    // 子の配置: ブロックとインラインの混在
    // ---------------------------------------------------------------

    private record InlineItem(String word, ComputedStyle style, boolean spaceBefore) {
    }

    /** インライン収集中の状態。テキストノード境界を越えて空白を引き継ぐ。 */
    private static final class InlineCollector {
        final List<InlineItem> items = new ArrayList<>();
        boolean pendingSpace;
    }

    private double layoutChildren(ElementImpl element, LayoutBox box, double contentX, double contentY,
                                  double contentWidth, double containingHeight) {
        double cursor = contentY;
        double previousBottomMargin = 0;
        boolean firstInFlow = true;
        InlineCollector inlineRun = new InlineCollector();
        List<ElementImpl> absoluteChildren = new ArrayList<>();

        var children = element.getChildNodes();
        for (int i = 0; i <= children.getLength(); i++) {
            Node node = i < children.getLength() ? children.item(i) : null;

            boolean flush = node == null;
            if (node instanceof Text text) {
                tokenizeInline(text.getData(), box.getStyle(), inlineRun);
            } else if (node instanceof ElementImpl child) {
                ComputedStyle childStyle = styles.get(child);
                String display = childStyle.display();
                if (display.equals("none")) {
                    // 配置しない
                } else if (childStyle.position().equals("absolute")
                        || childStyle.position().equals("fixed")) {
                    absoluteChildren.add(child);
                } else if (display.equals("inline")) {
                    collectInline(child, inlineRun);
                } else {
                    // block / inline-block / table-cell / list-item 等はブロックとして配置
                    flush = true;
                    double childMarginTop = marginsOf(childStyle, contentWidth).top();
                    double gap = firstInFlow ? childMarginTop
                            : Math.max(previousBottomMargin, childMarginTop);
                    // インライン run を先に流す
                    cursor = flushInlineRun(box, element, inlineRun.items, contentX, cursor, contentWidth);
                    inlineRun = new InlineCollector();
                    if (box.getChildren().size() > 0 && lastChildWasLine(box)) {
                        // 行の直後はマージン相殺の対象外
                        gap = childMarginTop;
                    }
                    LayoutBox childBox = layoutBlockElement(child, contentX, cursor + gap,
                            contentWidth, containingHeight);
                    box.addChild(childBox);
                    cursor = cursor + gap + childBox.getHeight();
                    previousBottomMargin = childBox.getMarginBottom();
                    firstInFlow = false;
                    flush = false;
                }
            }
            if (flush && !inlineRun.items.isEmpty()) {
                cursor = flushInlineRun(box, element, inlineRun.items, contentX, cursor, contentWidth);
                inlineRun = new InlineCollector();
                previousBottomMargin = 0;
                firstInFlow = false;
            }
        }

        double contentHeight = cursor - contentY;
        if (!firstInFlow) {
            contentHeight += previousBottomMargin;
        }

        // 絶対配置は通常フローから外して最後に配置する
        for (ElementImpl absoluteChild : absoluteChildren) {
            LayoutBox absoluteBox = layoutAbsolute(absoluteChild, element);
            if (absoluteBox != null) box.addChild(absoluteBox);
        }
        return contentHeight;
    }

    private boolean lastChildWasLine(LayoutBox box) {
        var children = box.getChildren();
        return !children.isEmpty() && children.get(children.size() - 1).getKind() == LayoutBox.Kind.TEXT_LINE;
    }

    private void collectInline(ElementImpl inlineElement, InlineCollector out) {
        ComputedStyle style = styles.get(inlineElement);
        var children = inlineElement.getChildNodes();
        for (int i = 0; i < children.getLength(); i++) {
            Node node = children.item(i);
            if (node instanceof Text text) {
                tokenizeInline(text.getData(), style, out);
            } else if (node instanceof ElementImpl child
                    && !styles.get(child).display().equals("none")) {
                collectInline(child, out);
            }
        }
    }

    /**
     * テキストを単語トークンへ分割する（空白は spaceBefore として保持）。
     * 末尾の空白は collector.pendingSpace として次のテキストノードへ引き継がれる
     * （要素境界で空白が消えないようにするため）。
     */
    private void tokenizeInline(String text, ComputedStyle style, InlineCollector collector) {
        List<InlineItem> items = collector.items;
        StringBuilder word = new StringBuilder();
        boolean spaceBefore = false;
        boolean pendingSpace = collector.pendingSpace;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (Character.isWhitespace(c)) {
                if (word.length() > 0) {
                    items.add(new InlineItem(word.toString(), style, spaceBefore));
                    word.setLength(0);
                }
                pendingSpace = true;
            } else if (isCjk(c)) {
                if (word.length() > 0) {
                    items.add(new InlineItem(word.toString(), style, spaceBefore));
                    word.setLength(0);
                }
                items.add(new InlineItem(String.valueOf(c), style, pendingSpace));
                spaceBefore = false;
                pendingSpace = false;
            } else {
                if (word.length() == 0) {
                    spaceBefore = pendingSpace;
                    pendingSpace = false;
                }
                word.append(c);
            }
        }
        if (word.length() > 0) {
            items.add(new InlineItem(word.toString(), style, spaceBefore));
        }
        collector.pendingSpace = pendingSpace;
    }

    private boolean isCjk(char c) {
        return c >= 0x2E80 && c != 0xFFFD;
    }

    private double measure(String word, ComputedStyle style) {
        return textMeasurer.measureText(word,
                com.github.jbk.rendering.FontDescriptor.from(style));
    }

    private double measureSpace(ComputedStyle style) {
        return textMeasurer.measureText(" ",
                com.github.jbk.rendering.FontDescriptor.from(style));
    }

    /** インライン run を行ボックスへ折り返して配置し、新しい cursor を返す。 */
    private double flushInlineRun(LayoutBox box, ElementImpl owner, List<InlineItem> run,
                                  double contentX, double cursor, double contentWidth) {
        if (run.isEmpty()) return cursor;
        String textAlign = box.getStyle().get("text-align");

        List<InlineItem> line = new ArrayList<>();
        double lineWidth = 0;
        for (InlineItem item : run) {
            double wordWidth = measure(item.word(), item.style());
            double spaceWidth = !line.isEmpty() && item.spaceBefore()
                    ? measureSpace(item.style()) : 0;
            if (!line.isEmpty() && lineWidth + spaceWidth + wordWidth > contentWidth) {
                cursor = emitLine(box, owner, line, lineWidth, textAlign, contentX, cursor, contentWidth);
                line = new ArrayList<>();
                lineWidth = 0;
                spaceWidth = 0;
            }
            line.add(item);
            lineWidth += spaceWidth + wordWidth;
        }
        if (!line.isEmpty()) {
            cursor = emitLine(box, owner, line, lineWidth, textAlign, contentX, cursor, contentWidth);
        }
        return cursor;
    }

    private double emitLine(LayoutBox box, ElementImpl owner, List<InlineItem> line, double lineWidth,
                            String textAlign, double contentX, double cursor, double contentWidth) {
        double lineHeight = 0;
        for (InlineItem item : line) {
            lineHeight = Math.max(lineHeight, item.style().lineHeightPx());
        }
        double x = switch (textAlign) {
            case "center" -> contentX + Math.max(0, (contentWidth - lineWidth) / 2);
            case "right", "end" -> contentX + Math.max(0, contentWidth - lineWidth);
            default -> contentX;
        };
        // スタイル付きランへ分割する（同じスタイルの連続は 1 ランにまとめる）。
        // ランごとにスタイルが保持されるため、行内の一部だけ色や太字が違う
        // テキストも正しく描画できる。
        List<LayoutBox.TextRun> runs = new ArrayList<>();
        StringBuilder fullText = new StringBuilder();
        double runX = x;
        double currentX = x;
        ComputedStyle currentStyle = null;
        StringBuilder currentText = new StringBuilder();
        double currentWidth = 0;
        for (int i = 0; i < line.size(); i++) {
            InlineItem item = line.get(i);
            double spaceWidth = i > 0 && item.spaceBefore() ? measureSpace(item.style()) : 0;
            double wordWidth = measure(item.word(), item.style());
            if (currentStyle != null && item.style() != currentStyle) {
                runs.add(new LayoutBox.TextRun(currentText.toString(), currentStyle, runX, currentWidth));
                currentText = new StringBuilder();
                currentWidth = 0;
                runX = currentX;
            }
            if (currentStyle == null) {
                runX = currentX;
            }
            currentStyle = item.style();
            if (i > 0 && item.spaceBefore()) {
                currentText.append(' ');
                fullText.append(' ');
            }
            currentText.append(item.word());
            fullText.append(item.word());
            currentWidth += spaceWidth + wordWidth;
            currentX += spaceWidth + wordWidth;
        }
        if (currentStyle != null) {
            runs.add(new LayoutBox.TextRun(currentText.toString(), currentStyle, runX, currentWidth));
        }
        ComputedStyle lineStyle = line.get(0).style();
        LayoutBox lineBox = new LayoutBox(LayoutBox.Kind.TEXT_LINE, owner, fullText.toString(), lineStyle);
        lineBox.setRuns(runs);
        lineBox.setGeometry(x, cursor, lineWidth, lineHeight, lineWidth, lineHeight);
        box.addChild(lineBox);
        return cursor + lineHeight;
    }

    // ---------------------------------------------------------------
    // 絶対配置
    // ---------------------------------------------------------------

    private LayoutBox layoutAbsolute(ElementImpl element, ElementImpl parentElement) {
        ComputedStyle style = styles.get(element);
        // 包含ブロック: position が static でない最も近い祖先、なければビューポート
        double cbX = 0;
        double cbY = 0;
        double cbWidth = viewportWidth;
        double cbHeight = viewportHeight;
        if (!style.position().equals("fixed")) {
            Node ancestor = parentElement;
            while (ancestor != null) {
                if (ancestor instanceof ElementImpl ancestorElement) {
                    LayoutBox ancestorBox = boxesByElement.get(ancestorElement);
                    if (ancestorBox != null && !styles.get(ancestorElement).position().equals("static")) {
                        cbX = ancestorBox.getX() + ancestorBox.getBorderLeft();
                        cbY = ancestorBox.getY() + ancestorBox.getBorderTop();
                        cbWidth = ancestorBox.getWidth()
                                - ancestorBox.getBorderLeft() * 2;
                        cbHeight = ancestorBox.getHeight();
                        break;
                    }
                }
                ancestor = ancestor.getParentNode();
            }
        }
        double left = style.resolveLengthPxOr("left", cbWidth, Double.NaN);
        double top = style.resolveLengthPxOr("top", cbHeight, Double.NaN);
        double marginOriginX = cbX + (Double.isNaN(left) ? 0 : left);
        double borderBoxY = cbY + (Double.isNaN(top) ? 0 : top);
        return layoutBlockElement(element, marginOriginX, borderBoxY, cbWidth, cbHeight);
    }
}
