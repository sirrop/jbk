package com.example.javabrowser;

import javafx.application.Platform;
import javafx.beans.property.ReadOnlyDoubleProperty;
import javafx.concurrent.Worker;
import javafx.geometry.Insets;
import javafx.scene.control.Label;
import javafx.scene.control.ProgressBar;
import javafx.scene.control.Tab;
import javafx.scene.control.TextField;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.scene.web.WebEngine;
import javafx.scene.web.WebHistory;
import javafx.scene.web.WebView;

import java.io.UnsupportedEncodingException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

/**
 * 1つのタブ分の画面と WebEngine をまとめたクラス。
 *
 * タブごとに WebView / WebEngine を持つことで、
 * 戻る・進むの履歴がタブ単位で独立します。
 */
public class BrowserTab extends BorderPane {

    /** ホームページ */
    static final String HOME_URL = "https://duckduckgo.com/";

    /** 検索に使う URL のひな形（%s に検索語が入る） */
    private static final String SEARCH_URL = "https://duckduckgo.com/?q=%s";

    private final WebView webView = new WebView();
    private final WebEngine engine = webView.getEngine();
    private final TextField addressBar = new TextField();
    private final ProgressBar progressBar = new ProgressBar(0);
    private final Label statusLabel = new Label("準備完了");
    private final Tab tab = new Tab("新しいタブ", this);

    private double zoom = 1.0;

    public BrowserTab(Main app) {
        // ---- アドレスバー ----
        addressBar.setPromptText("URL または検索語を入力（Ctrl+L）");
        addressBar.setOnAction(e -> navigate(addressBar.getText()));
        HBox.setHgrow(addressBar, Priority.ALWAYS);

        // ページ側から URL が変わったら（リンククリック等）アドレスバーへ反映
        engine.locationProperty().addListener((obs, oldLoc, newLoc) -> {
            if (newLoc != null && !addressBar.isFocused()) {
                addressBar.setText(newLoc);
            }
        });

        // ページタイトルをタブ名へ反映
        engine.titleProperty().addListener((obs, oldTitle, newTitle) -> {
            if (newTitle != null && !newTitle.isBlank()) {
                tab.setText(newTitle.length() > 24 ? newTitle.substring(0, 24) + "…" : newTitle);
                tab.setTooltip(new javafx.scene.control.Tooltip(newTitle));
            }
        });

        // ---- 読み込み状態 ----
        Worker<Void> worker = engine.getLoadWorker();
        worker.stateProperty().addListener((obs, oldState, newState) -> {
            switch (newState) {
                case RUNNING -> statusLabel.setText("読み込み中… " + engine.getLocation());
                case SUCCEEDED -> statusLabel.setText("完了");
                case FAILED -> statusLabel.setText("読み込みに失敗しました: "
                        + (worker.getException() != null ? worker.getException().getMessage() : "不明なエラー"));
                default -> { /* SCHEDULED / READY / CANCELLED は何もしない */ }
            }
        });
        progressBar.progressProperty().bind(worker.progressProperty());
        progressBar.visibleProperty().bind(worker.stateProperty().isEqualTo(Worker.State.RUNNING));

        // target="_blank" などのポップアップは新しいタブで開く
        engine.setCreatePopupHandler(features -> {
            BrowserTab popup = app.newTab("");
            return popup.getEngine();
        });

        // JavaScript の alert() をステータスバーにも出す
        engine.setOnAlert(event -> statusLabel.setText(event.getData()));

        // ---- レイアウト ----
        VBox top = new VBox(addressBar, progressBar);
        progressBar.setMaxWidth(Double.MAX_VALUE);
        progressBar.setPrefHeight(4);

        HBox status = new HBox(statusLabel);
        status.setPadding(new Insets(3, 8, 3, 8));

        setTop(top);
        setCenter(webView);
        setBottom(status);
    }

    // ---------------------------------------------------------------
    // 公開 API
    // ---------------------------------------------------------------

    public Tab getTab() {
        return tab;
    }

    public WebEngine getEngine() {
        return engine;
    }

    public String getCurrentUrl() {
        String loc = engine.getLocation();
        return loc == null ? "" : loc;
    }

    public String getTitle() {
        String t = engine.getTitle();
        return (t == null || t.isBlank()) ? getCurrentUrl() : t;
    }

    public ReadOnlyDoubleProperty progressProperty() {
        return engine.getLoadWorker().progressProperty();
    }

    public void focusAddressBar() {
        Platform.runLater(() -> {
            addressBar.requestFocus();
            addressBar.selectAll();
        });
    }

    /**
     * 入力文字列を解釈して移動する。
     * - "https://…" / "http://…" ならそのまま
     * - ドットを含み空白がなければ URL とみなし https:// を補う
     * - それ以外は検索語として検索エンジンへ渡す
     */
    public void navigate(String input) {
        if (input == null) return;
        String text = input.trim();
        if (text.isEmpty()) return;

        String url;
        if (text.startsWith("http://") || text.startsWith("https://") || text.startsWith("file:")) {
            url = text;
        } else if (!text.contains(" ") && text.contains(".")) {
            url = "https://" + text;
        } else {
            try {
                url = String.format(SEARCH_URL,
                        URLEncoder.encode(text, StandardCharsets.UTF_8.name()));
            } catch (UnsupportedEncodingException e) {
                url = String.format(SEARCH_URL, text);
            }
        }
        addressBar.setText(url);
        engine.load(url);
    }

    public void goHome() {
        engine.load(HOME_URL);
    }

    public void reload() {
        engine.reload();
    }

    public void stop() {
        engine.getLoadWorker().cancel();
    }

    public void goBack() {
        moveHistory(-1);
    }

    public void goForward() {
        moveHistory(1);
    }

    public boolean canGoBack() {
        WebHistory h = engine.getHistory();
        return h.getCurrentIndex() > 0;
    }

    public boolean canGoForward() {
        WebHistory h = engine.getHistory();
        return h.getCurrentIndex() + 1 < h.getEntries().size();
    }

    private void moveHistory(int offset) {
        WebHistory h = engine.getHistory();
        int target = h.getCurrentIndex() + offset;
        if (target >= 0 && target < h.getEntries().size()) {
            try {
                h.go(offset);
            } catch (IndexOutOfBoundsException ignored) {
                // 履歴が読み込み中に変わった場合は何もしない
            }
        }
    }

    /** ページ内検索（WebView には標準の検索 API がないため JavaScript の window.find を使う） */
    public boolean findInPage(String word) {
        if (word == null || word.isEmpty()) return false;
        String escaped = word.replace("\\", "\\\\").replace("'", "\\'");
        Object result = engine.executeScript("window.find('" + escaped + "')");
        return Boolean.TRUE.equals(result);
    }

    public void zoomIn() {
        setZoom(zoom + 0.1);
    }

    public void zoomOut() {
        setZoom(zoom - 0.1);
    }

    public void resetZoom() {
        setZoom(1.0);
    }

    private void setZoom(double value) {
        zoom = Math.max(0.5, Math.min(3.0, value));
        webView.setZoom(zoom);
        statusLabel.setText("ズーム: " + Math.round(zoom * 100) + "%");
    }
}
