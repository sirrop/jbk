package com.example.javabrowser;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * ブックマークの保存・読み込み。
 * 形式は 1 行 1 件の「タイトル<TAB>URL」で、
 * ~/.java-web-browser/bookmarks.tsv に保存します。
 */
public class BookmarkStore {

    public record Bookmark(String title, String url) {}

    private final Path file;
    private final List<Bookmark> bookmarks = new ArrayList<>();

    public BookmarkStore() {
        this.file = Path.of(System.getProperty("user.home"),
                ".java-web-browser", "bookmarks.tsv");
        load();
    }

    public List<Bookmark> getAll() {
        return List.copyOf(bookmarks);
    }

    public void add(String title, String url) {
        if (url == null || url.isBlank()) return;
        bookmarks.removeIf(b -> b.url().equals(url));
        bookmarks.add(new Bookmark(
                (title == null || title.isBlank()) ? url : title.replace("\t", " ").replace("\n", " "),
                url));
        save();
    }

    public void remove(Bookmark bookmark) {
        bookmarks.remove(bookmark);
        save();
    }

    private void load() {
        if (!Files.exists(file)) return;
        try {
            for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
                String[] parts = line.split("\t", 2);
                if (parts.length == 2) {
                    bookmarks.add(new Bookmark(parts[0], parts[1]));
                }
            }
        } catch (IOException e) {
            System.err.println("ブックマークの読み込みに失敗しました: " + e.getMessage());
        }
    }

    private void save() {
        try {
            Files.createDirectories(file.getParent());
            List<String> lines = new ArrayList<>();
            for (Bookmark b : bookmarks) {
                lines.add(b.title() + "\t" + b.url());
            }
            Files.write(file, lines, StandardCharsets.UTF_8);
        } catch (IOException e) {
            System.err.println("ブックマークの保存に失敗しました: " + e.getMessage());
        }
    }
}
