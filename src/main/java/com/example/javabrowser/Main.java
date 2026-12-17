package com.example.javabrowser;

import javafx.application.Application;
import javafx.application.Platform;
import javafx.scene.Scene;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ListView;
import javafx.scene.control.Menu;
import javafx.scene.control.MenuBar;
import javafx.scene.control.MenuItem;
import javafx.scene.control.SeparatorMenuItem;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.control.TextInputDialog;
import javafx.scene.control.ToolBar;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyCodeCombination;
import javafx.scene.input.KeyCombination;
import javafx.scene.layout.BorderPane;
import javafx.stage.Stage;

import java.util.Optional;

/**
 * JavaFX WebView を使ったシンプルなタブ型 Web ブラウザ。
 *
 * 機能:
 *  - タブ（追加 / 閉じる / ポップアップを新タブで開く）
 *  - 戻る / 進む / 再読み込み / 停止 / ホーム
 *  - アドレスバー（URL 補完とキーワード検索の両対応）
 *  - ブックマーク（追加・一覧・削除、ファイルに永続化）
 *  - ページ内検索、ズーム
 *  - キーボードショートカット
 *
 * 実行: mvn javafx:run   （pom.xml 参照）
 */
public class Main extends Application {

    private final TabPane tabPane = new TabPane();
    private final BookmarkStore bookmarkStore = new BookmarkStore();
    private Menu bookmarkMenu;

    public static void main(String[] args) {
        launch(args);
    }

    @Override
    public void start(Stage stage) {
        BorderPane root = new BorderPane();
        root.setTop(new javafx.scene.layout.VBox(buildMenuBar(), buildToolBar()));
        root.setCenter(tabPane);

        tabPane.setTabClosingPolicy(TabPane.TabClosingPolicy.ALL_TABS);
        tabPane.getSelectionModel().selectedItemProperty().addListener((obs, oldTab, newTab) -> {
            if (newTab != null) {
                stage.setTitle(((BrowserTab) newTab.getContent()).getTitle() + " - Java Browser");
            }
        });

        newTab(BrowserTab.HOME_URL);

        Scene scene = new Scene(root, 1100, 750);
        registerShortcuts(scene);

        stage.setScene(scene);
        stage.setTitle("Java Browser");
        stage.show();

        currentTab().focusAddressBar();
    }

    // ---------------------------------------------------------------
    // タブ管理
    // ---------------------------------------------------------------

    /** 新しいタブを作って選択し、そのタブを返す。url が空ならホームを開く。 */
    public BrowserTab newTab(String url) {
        BrowserTab browserTab = new BrowserTab(this);
        Tab tab = browserTab.getTab();
        tab.setOnClosed(e -> {
            if (tabPane.getTabs().isEmpty()) {
                Platform.exit();
            }
        });
        tabPane.getTabs().add(tab);
        tabPane.getSelectionModel().select(tab);
        browserTab.navigate(url == null || url.isBlank() ? BrowserTab.HOME_URL : url);
        return browserTab;
    }

    private BrowserTab currentTab() {
        Tab selected = tabPane.getSelectionModel().getSelectedItem();
        return selected == null ? null : (BrowserTab) selected.getContent();
    }

    private void closeCurrentTab() {
        Tab selected = tabPane.getSelectionModel().getSelectedItem();
        if (selected != null) {
            tabPane.getTabs().remove(selected);
            if (tabPane.getTabs().isEmpty()) {
                Platform.exit();
            }
        }
    }

    // ---------------------------------------------------------------
    // メニューバー / ツールバー
    // ---------------------------------------------------------------

    private MenuBar buildMenuBar() {
        MenuItem newTabItem = new MenuItem("新しいタブ (Ctrl+T)");
        newTabItem.setOnAction(e -> newTab(""));

        MenuItem closeTabItem = new MenuItem("タブを閉じる (Ctrl+W)");
        closeTabItem.setOnAction(e -> closeCurrentTab());

        MenuItem findItem = new MenuItem("ページ内検索 (Ctrl+F)");
        findItem.setOnAction(e -> showFindDialog());

        MenuItem quitItem = new MenuItem("終了");
        quitItem.setOnAction(e -> Platform.exit());

        Menu fileMenu = new Menu("ファイル");
        fileMenu.getItems().addAll(newTabItem, closeTabItem, new SeparatorMenuItem(), findItem,
                new SeparatorMenuItem(), quitItem);

        MenuItem addBookmarkItem = new MenuItem("現在のページを追加 (Ctrl+D)");
        addBookmarkItem.setOnAction(e -> addCurrentPageToBookmarks());

        bookmarkMenu = new Menu("ブックマーク");
        rebuildBookmarkMenu(addBookmarkItem);

        MenuItem zoomInItem = new MenuItem("拡大 (Ctrl++)");
        zoomInItem.setOnAction(e -> currentTab().zoomIn());
        MenuItem zoomOutItem = new MenuItem("縮小 (Ctrl+-)");
        zoomOutItem.setOnAction(e -> currentTab().zoomOut());
        MenuItem zoomResetItem = new MenuItem("ズームをリセット (Ctrl+0)");
        zoomResetItem.setOnAction(e -> currentTab().resetZoom());

        Menu viewMenu = new Menu("表示");
        viewMenu.getItems().addAll(zoomInItem, zoomOutItem, zoomResetItem);

        return new MenuBar(fileMenu, bookmarkMenu, viewMenu);
    }

    private void rebuildBookmarkMenu(MenuItem addBookmarkItem) {
        bookmarkMenu.getItems().clear();
        bookmarkMenu.getItems().addAll(addBookmarkItem, new SeparatorMenuItem());
        for (BookmarkStore.Bookmark b : bookmarkStore.getAll()) {
            MenuItem item = new MenuItem(b.title());
            item.setOnAction(e -> {
                BrowserTab tab = currentTab();
                if (tab != null) tab.navigate(b.url());
            });
            bookmarkMenu.getItems().add(item);
        }
        if (!bookmarkStore.getAll().isEmpty()) {
            MenuItem manageItem = new MenuItem("ブックマークを管理…");
            manageItem.setOnAction(e -> showBookmarkManager(addBookmarkItem));
            bookmarkMenu.getItems().addAll(new SeparatorMenuItem(), manageItem);
        }
    }

    private ToolBar buildToolBar() {
        Button backBtn = new Button("← 戻る");
        backBtn.setOnAction(e -> currentTab().goBack());

        Button forwardBtn = new Button("進む →");
        forwardBtn.setOnAction(e -> currentTab().goForward());

        Button reloadBtn = new Button("↻ 再読み込み");
        reloadBtn.setOnAction(e -> currentTab().reload());

        Button stopBtn = new Button("■ 停止");
        stopBtn.setOnAction(e -> currentTab().stop());

        Button homeBtn = new Button("⌂ ホーム");
        homeBtn.setOnAction(e -> currentTab().goHome());

        Button newTabBtn = new Button("＋ 新しいタブ");
        newTabBtn.setOnAction(e -> {
            newTab("");
            currentTab().focusAddressBar();
        });

        Button bookmarkBtn = new Button("★ ブックマーク追加");
        bookmarkBtn.setOnAction(e -> addCurrentPageToBookmarks());

        Button findBtn = new Button("🔍 ページ内検索");
        findBtn.setOnAction(e -> showFindDialog());

        return new ToolBar(backBtn, forwardBtn, reloadBtn, stopBtn, homeBtn,
                newTabBtn, bookmarkBtn, findBtn);
    }

    // ---------------------------------------------------------------
    // ダイアログ
    // ---------------------------------------------------------------

    private void addCurrentPageToBookmarks() {
        BrowserTab tab = currentTab();
        if (tab == null || tab.getCurrentUrl().isBlank()) return;

        TextInputDialog dialog = new TextInputDialog(tab.getTitle());
        dialog.setTitle("ブックマーク追加");
        dialog.setHeaderText(tab.getCurrentUrl());
        dialog.setContentText("ブックマーク名:");
        Optional<String> name = dialog.showAndWait();
        name.ifPresent(n -> {
            bookmarkStore.add(n, tab.getCurrentUrl());
            // メニューを作り直す（先頭の「追加」項目は使い回す）
            MenuItem addItem = new MenuItem("現在のページを追加 (Ctrl+D)");
            addItem.setOnAction(e -> addCurrentPageToBookmarks());
            rebuildBookmarkMenu(addItem);
        });
    }

    private void showBookmarkManager(MenuItem addBookmarkItem) {
        ListView<BookmarkStore.Bookmark> list = new ListView<>();
        list.getItems().addAll(bookmarkStore.getAll());
        list.setCellFactory(view -> new javafx.scene.control.ListCell<>() {
            @Override
            protected void updateItem(BookmarkStore.Bookmark item, boolean empty) {
                super.updateItem(item, empty);
                setText(empty || item == null ? null : item.title() + "  —  " + item.url());
            }
        });

        Alert alert = new Alert(Alert.AlertType.INFORMATION);
        alert.setTitle("ブックマーク管理");
        alert.setHeaderText("ダブルクリックで開く / Delete キーで削除");
        alert.getDialogPane().setContent(list);
        list.setOnMouseClicked(e -> {
            if (e.getClickCount() == 2 && list.getSelectionModel().getSelectedItem() != null) {
                currentTab().navigate(list.getSelectionModel().getSelectedItem().url());
                alert.close();
            }
        });
        list.setOnKeyPressed(e -> {
            BookmarkStore.Bookmark selected = list.getSelectionModel().getSelectedItem();
            if (e.getCode() == KeyCode.DELETE && selected != null) {
                bookmarkStore.remove(selected);
                list.getItems().remove(selected);
                rebuildBookmarkMenu(addBookmarkItem);
            }
        });
        alert.showAndWait();
    }

    private void showFindDialog() {
        BrowserTab tab = currentTab();
        if (tab == null) return;
        TextInputDialog dialog = new TextInputDialog();
        dialog.setTitle("ページ内検索");
        dialog.setHeaderText(null);
        dialog.setContentText("検索語:");
        dialog.showAndWait().ifPresent(word -> {
            if (!tab.findInPage(word)) {
                Alert alert = new Alert(Alert.AlertType.INFORMATION,
                        "「" + word + "」は見つかりませんでした。");
                alert.setHeaderText(null);
                alert.showAndWait();
            }
        });
    }

    // ---------------------------------------------------------------
    // ショートカット
    // ---------------------------------------------------------------

    private void registerShortcuts(Scene scene) {
        scene.getAccelerators().put(
                new KeyCodeCombination(KeyCode.T, KeyCombination.CONTROL_DOWN),
                () -> { newTab(""); currentTab().focusAddressBar(); });
        scene.getAccelerators().put(
                new KeyCodeCombination(KeyCode.W, KeyCombination.CONTROL_DOWN),
                this::closeCurrentTab);
        scene.getAccelerators().put(
                new KeyCodeCombination(KeyCode.L, KeyCombination.CONTROL_DOWN),
                () -> currentTab().focusAddressBar());
        scene.getAccelerators().put(
                new KeyCodeCombination(KeyCode.F, KeyCombination.CONTROL_DOWN),
                this::showFindDialog);
        scene.getAccelerators().put(
                new KeyCodeCombination(KeyCode.D, KeyCombination.CONTROL_DOWN),
                this::addCurrentPageToBookmarks);
        scene.getAccelerators().put(
                new KeyCodeCombination(KeyCode.R, KeyCombination.CONTROL_DOWN),
                () -> currentTab().reload());
        scene.getAccelerators().put(
                new KeyCodeCombination(KeyCode.F5),
                () -> currentTab().reload());
        scene.getAccelerators().put(
                new KeyCodeCombination(KeyCode.LEFT, KeyCombination.ALT_DOWN),
                () -> currentTab().goBack());
        scene.getAccelerators().put(
                new KeyCodeCombination(KeyCode.RIGHT, KeyCombination.ALT_DOWN),
                () -> currentTab().goForward());
        scene.getAccelerators().put(
                new KeyCodeCombination(KeyCode.PLUS, KeyCombination.CONTROL_DOWN),
                () -> currentTab().zoomIn());
        scene.getAccelerators().put(
                new KeyCodeCombination(KeyCode.MINUS, KeyCombination.CONTROL_DOWN),
                () -> currentTab().zoomOut());
        scene.getAccelerators().put(
                new KeyCodeCombination(KeyCode.DIGIT0, KeyCombination.CONTROL_DOWN),
                () -> currentTab().resetZoom());
    }
}
