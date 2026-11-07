package com.noveldownloader;

public class ChapterInfo {
    public final String title;
    public final String url;
    // 由多个下载线程写入、主线程/导出线程读取；volatile 保证可见性，
    // 不依赖 AtomicInteger + Handler.post 这条脆弱的 happens-before 链
    public volatile String content;

    public ChapterInfo(String title, String url) {
        this.title = title != null ? title.trim() : "";
        this.url = url;
    }
}
