package com.noveldownloader;

import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 并发下载全部章节正文。
 * - 线程数可配置（默认 8，界面层可让用户按站点调整）
 * - 取消后立即停止进度刷新，已抓取内容保留
 * - 已有正文的章节自动跳过（取消后再次导出可断点续传）
 */
public class DownloadTask {

    private static final String TAG = "DownloadTask";

    /** 默认并发数：原为 3，偏保守；网络请求是 IO 密集型，适度提高可显著缩短整本耗时 */
    public static final int DEFAULT_THREADS = 8;
    public static final int MIN_THREADS = 1;
    public static final int MAX_THREADS = 16;

    public interface ProgressListener {
        void onProgress(int done, int total, String lastTitle);
        void onComplete(int success, int failed);
    }

    private final NovelParser parser = new NovelParser();
    private final NovelParser.CancelToken token = new NovelParser.CancelToken();
    private ExecutorService pool;
    private int threadCount = DEFAULT_THREADS;

    /** 正文由脚本动态填充的站点需要浏览器内核兜底（由界面层注入 WebView 实现） */
    public void setContentRenderer(NovelParser.ContentRenderer renderer) {
        parser.setContentRenderer(renderer);
    }

    /** 设置并发下载线程数（会夹到 [MIN_THREADS, MAX_THREADS]），需在 start() 之前调用 */
    public void setThreadCount(int count) {
        threadCount = Math.max(MIN_THREADS, Math.min(MAX_THREADS, count));
    }

    public int getThreadCount() {
        return threadCount;
    }

    /** 并发数提高后适当缩短单次连接超时：慢站点不应占着线程拖慢整本 */
    public void setTimeoutMs(int ms) {
        parser.setTimeoutMs(ms);
    }

    public void cancel() {
        token.cancelled = true;
        if (pool != null) pool.shutdownNow();
        Logger.i(TAG, "下载任务已取消，已抓取章节保留");
    }

    public void start(NovelResult novel, ProgressListener listener) {
        List<ChapterInfo> chapters = novel.chapters;
        int total = chapters.size();
        AtomicInteger done = new AtomicInteger(0);
        AtomicInteger success = new AtomicInteger(0);
        AtomicInteger failed = new AtomicInteger(0);

        Logger.i(TAG, "开始下载《" + novel.title + "》 共 " + total + " 章, 并发线程数 " + threadCount);
        // 章节数可能少于线程数，没必要开那么多空线程
        pool = Executors.newFixedThreadPool(Math.min(threadCount, Math.max(1, total)));

        for (int i = 0; i < total; i++) {
            final int idx = i;
            final ChapterInfo ch = chapters.get(i);
            pool.execute(() -> {
                if (token.cancelled) return;
                try {
                    if (ch.content != null && !ch.content.isEmpty()) {
                        // 已有内容（上次下载/取消保留），跳过
                        success.incrementAndGet();
                    } else {
                        ch.content = parser.fetchChapterContent(ch, null, token);
                        if (ch.content == null || ch.content.isEmpty()) {
                            failed.incrementAndGet();
                            Logger.e(TAG, "第" + (idx + 1) + "章《" + ch.title + "》内容为空");
                        } else {
                            success.incrementAndGet();
                        }
                    }
                } catch (Exception e) {
                    // 不能只抓 IOException：Jsoup 解析/WebView 渲染等可能抛 RuntimeException。
                    // 以前这种异常会让工作线程静默死亡、done 不递增，onComplete 永不触发，
                    // 界面会永久卡在"下载中"。
                    failed.incrementAndGet();
                    ch.content = "";
                    Logger.e(TAG, "第" + (idx + 1) + "章《" + ch.title + "》下载失败: " + e);
                } finally {
                    // 无论成功/失败/异常，都要推进进度并在最后一章触发完成回调。
                    int d = done.incrementAndGet();
                    if (!token.cancelled && listener != null) {
                        listener.onProgress(d, total, ch.title);
                        if (d == total) {
                            listener.onComplete(success.get(), failed.get());
                        }
                    }
                }
            });
        }
        pool.shutdown();
    }
}
