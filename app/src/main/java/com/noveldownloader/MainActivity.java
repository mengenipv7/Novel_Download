package com.noveldownloader;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.DocumentsContract;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ListView;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

public class MainActivity extends Activity {

    private static final String TAG = "MainActivity";
    private static final int WRITE_BOOK_CODE = 1001;
    private static final int PICK_TREE_CODE = 1002;

    private static final String PREF_THREADS = "download_threads";
    /** 界面上循环切换的并发档位 */
    private static final int[] THREAD_CHOICES = {4, 8, 12, 16};

    // 预览页直接读取当前已解析的小说
    public static NovelResult currentNovel;

    private EditText etUrl;
    private Button btnParse, btnExport, btnCancel, btnOpenFile;
    private android.view.View btnLog, btnChooseDir;
    private TextView tvThreads, tvNovelInfo, tvStatus, tvVersion, tvSavePath;
    private ProgressBar progressBar;
    private ListView listView;
    private ChapterAdapter adapter;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final NovelParser parser = new NovelParser();
    private DownloadTask downloadTask;
    private Uri lastExportUri;

    private Uri saveTreeUri; // 用户选择的下载目录
    private int downloadThreads = DownloadTask.DEFAULT_THREADS;
    private long lastListRefreshAt = 0L; // 进度列表刷新节流

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);
        Logger.init(getFilesDir());
        Logger.i(TAG, "应用启动 v" + BuildConfig.VERSION_NAME + " (" + BuildConfig.VERSION_CODE + ")");

        etUrl = findViewById(R.id.etUrl);
        btnParse = findViewById(R.id.btnParse);
        btnExport = findViewById(R.id.btnExport);
        btnCancel = findViewById(R.id.btnCancel);
        btnLog = findViewById(R.id.btnLog);
        btnOpenFile = findViewById(R.id.btnOpenFile);
        btnChooseDir = findViewById(R.id.btnChooseDir);
        tvThreads = findViewById(R.id.btnThreads);
        tvNovelInfo = findViewById(R.id.tvNovelInfo);
        tvStatus = findViewById(R.id.tvStatus);
        tvVersion = findViewById(R.id.tvVersion);
        tvSavePath = findViewById(R.id.tvSavePath);
        progressBar = findViewById(R.id.progressBar);
        listView = findViewById(R.id.listViewChapters);
        adapter = new ChapterAdapter();
        listView.setAdapter(adapter);

        tvVersion.setText("版本 v" + BuildConfig.VERSION_NAME + " (构建 " + BuildConfig.VERSION_CODE + ")");
        TextView tvHeaderVersion = findViewById(R.id.tvHeaderVersion);
        tvHeaderVersion.setText("v" + BuildConfig.VERSION_NAME);
        android.widget.ImageView btnLogTop = findViewById(R.id.btnLogTop);
        btnLogTop.setOnClickListener(v -> startActivity(new Intent(this, LogActivity.class)));

        SharedPreferences prefs = getPreferences(MODE_PRIVATE);
        // 回填上次成功请求解析的地址（原来只写不读，等于"记住 URL"是半成品）
        etUrl.setText(prefs.getString("last_url", ""));
        restoreSaveDir(prefs.getString("save_tree", null));
        downloadThreads = prefs.getInt(PREF_THREADS, DownloadTask.DEFAULT_THREADS);
        updateThreadsLabel();

        btnParse.setOnClickListener(v -> startParse());
        btnExport.setOnClickListener(v -> startExport());
        btnCancel.setOnClickListener(v -> cancelDownload());
        btnLog.setOnClickListener(v -> startActivity(new Intent(this, LogActivity.class)));
        btnOpenFile.setOnClickListener(v -> openExportedFile());
        btnChooseDir.setOnClickListener(v -> pickSaveDir());
        tvThreads.setOnClickListener(v -> cycleThreads());

        // 点击目录条目 → 预览正文
        listView.setOnItemClickListener((parent, view, position, id) -> {
            Intent it = new Intent(this, ChapterPreviewActivity.class);
            it.putExtra("index", position);
            startActivity(it);
        });

        // 旋转/重建 Activity 后静态 currentNovel 仍在，但 adapter、标题、状态、导出按钮
        // 都是新建的空状态。用保存的小说回填恢复完整界面，避免用户重新解析一遍。
        if (currentNovel != null) {
            restoreNovelUi(currentNovel);
        }
        setStateIdle();
        if (currentNovel != null) setStateParsed();
    }

    private void updateThreadsLabel() {
        tvThreads.setText("并发 " + downloadThreads);
    }

    /** 点击在 4/8/12/16 档位间循环切换，并持久化；下次导出即生效 */
    private void cycleThreads() {
        int next = THREAD_CHOICES[0];
        for (int i = 0; i < THREAD_CHOICES.length; i++) {
            if (THREAD_CHOICES[i] == downloadThreads) {
                next = THREAD_CHOICES[(i + 1) % THREAD_CHOICES.length];
                break;
            }
        }
        downloadThreads = next;
        getPreferences(MODE_PRIVATE).edit().putInt(PREF_THREADS, downloadThreads).apply();
        updateThreadsLabel();
        Toast.makeText(this, "下载并发已设为 " + downloadThreads + " 线程（下次导出生效）", Toast.LENGTH_SHORT).show();
        Logger.i(TAG, "用户设置下载并发数: " + downloadThreads);
    }

    /** 用已解析的小说恢复界面（onCreate 重建时调用） */
    private void restoreNovelUi(NovelResult result) {
        adapter.setItems(result.chapters);
        tvNovelInfo.setText("《" + result.title + "》" +
                (result.author.isEmpty() ? "" : "  作者: " + result.author) +
                "  共 " + result.chapters.size() + " 章（点击章节可预览）");
        tvStatus.setText("目录解析完成，可点击章节预览或导出 TXT");
    }

    // ---------- 解析 ----------

    private void startParse() {
        String url = etUrl.getText().toString().trim();
        if (url.isEmpty()) {
            Toast.makeText(this, "请输入小说目录页地址", Toast.LENGTH_SHORT).show();
            return;
        }
        getPreferences(MODE_PRIVATE).edit().putString("last_url", url).apply();
        Logger.i(TAG, "用户请求解析目录: " + url);
        setStateParsing();
        new Thread(() -> {
            try {
                NovelResult result = parser.parseNovel(url, null);
                handler.post(() -> onParseSuccess(result));
            } catch (Exception e) {
                Logger.e(TAG, "目录解析失败", e);
                handler.post(() -> onParseFail(e.getMessage()));
            }
        }).start();
    }

    private void onParseSuccess(NovelResult result) {
        currentNovel = result;
        adapter.setItems(result.chapters);
        tvNovelInfo.setText("《" + result.title + "》" +
                (result.author.isEmpty() ? "" : "  作者: " + result.author) +
                "  共 " + result.chapters.size() + " 章（点击章节可预览）");
        tvStatus.setText("目录解析完成，可点击章节预览或导出 TXT");
        Logger.i(TAG, "目录解析成功: " + result.chapters.size() + " 章");
        setStateParsed();
    }

    private void onParseFail(String msg) {
        tvStatus.setText("解析失败: " + msg);
        Toast.makeText(this, "解析失败: " + msg, Toast.LENGTH_LONG).show();
        setStateIdle();
    }

    // ---------- 整本导出 ----------

    private void startExport() {
        if (currentNovel == null || currentNovel.chapters.isEmpty()) {
            Toast.makeText(this, "请先解析目录", Toast.LENGTH_SHORT).show();
            return;
        }
        Logger.i(TAG, "用户请求导出《" + currentNovel.title + "》, 并发 " + downloadThreads + " 线程");
        setStateDownloading();
        lastListRefreshAt = 0L;
        downloadTask = new DownloadTask();
        downloadTask.setThreadCount(downloadThreads);
        // 并发提高后适当缩短单次超时，避免个别慢站点占住线程拖慢整本
        downloadTask.setTimeoutMs(12000);
        downloadTask.setContentRenderer(new WebViewRenderer(this));
        downloadTask.start(currentNovel, new DownloadTask.ProgressListener() {
            @Override
            public void onProgress(int done, int total, String lastTitle) {
                handler.post(() -> {
                    progressBar.setMax(total);
                    progressBar.setProgress(done);
                    tvStatus.setText("下载中 " + done + "/" + total
                            + " (" + downloadThreads + "线程)  最近: " + lastTitle);
                    // 高并发下每章都全量重绘列表开销大：限制刷新频率，末章必刷
                    long now = System.currentTimeMillis();
                    if (done == total || now - lastListRefreshAt >= 300L) {
                        lastListRefreshAt = now;
                        adapter.refresh();
                    }
                });
            }

            @Override
            public void onComplete(int success, int failed) {
                handler.post(() -> finishExport(success, failed));
            }
        });
    }

    private void finishExport(int success, int failed) {
        if (failed > 0) {
            tvStatus.setText("正文下载完成（成功 " + success + " 失败 " + failed + "），正在写出 TXT...");
        } else {
            tvStatus.setText("正文下载完成，正在写出 TXT...");
        }
        String fileName = FileExporter.sanitize(
                currentNovel.title.isEmpty() ? "未命名小说" : currentNovel.title) + ".txt";

        if (saveTreeUri != null) {
            // 已选择下载目录：直接写入
            Uri tree = saveTreeUri;
            NovelResult novel = currentNovel;
            new Thread(() -> {
                try {
                    Uri doc = FileExporter.createInTree(this, tree, fileName, FileExporter.buildBookText(novel));
                    lastExportUri = doc;
                    handler.post(() -> {
                        tvStatus.setText("导出完成: " + fileName + "  (位于已选下载目录, 失败 " + failed + " 章)");
                        Toast.makeText(this, "已保存到下载目录: " + fileName, Toast.LENGTH_LONG).show();
                        btnOpenFile.setVisibility(View.VISIBLE);
                        setStateParsed();
                    });
                } catch (Exception e) {
                    Logger.e(TAG, "写入下载目录失败", e);
                    handler.post(() -> {
                        tvStatus.setText("写出失败: " + e.getMessage());
                        setStateParsed();
                    });
                }
            }).start();
        } else {
            // 未选择目录：弹出系统"另存为"，用户自选位置
            Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            intent.setType("text/plain");
            intent.putExtra(Intent.EXTRA_TITLE, fileName);
            startActivityForResult(intent, WRITE_BOOK_CODE);
        }
    }

    private void writeBookTo(Uri uri) {
        NovelResult novel = currentNovel;
        new Thread(() -> {
            try {
                FileExporter.writeToUri(this, uri, FileExporter.buildBookText(novel));
                lastExportUri = uri;
                handler.post(() -> {
                    tvStatus.setText("导出完成: " + uri.getLastPathSegment());
                    Toast.makeText(this, "TXT 已保存", Toast.LENGTH_LONG).show();
                    btnOpenFile.setVisibility(View.VISIBLE);
                    setStateParsed();
                });
            } catch (Exception e) {
                Logger.e(TAG, "写出失败", e);
                handler.post(() -> {
                    tvStatus.setText("写出失败: " + e.getMessage());
                    setStateParsed();
                });
            }
        }).start();
    }

    private void cancelDownload() {
        if (downloadTask != null) {
            downloadTask.cancel();
            tvStatus.setText("已取消下载");
            setStateParsed();
        }
    }

    private void openExportedFile() {
        if (lastExportUri == null) return;
        try {
            Intent intent = new Intent(Intent.ACTION_VIEW);
            intent.setDataAndType(lastExportUri, "text/plain");
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(Intent.createChooser(intent, "打开 TXT"));
        } catch (Exception e) {
            Toast.makeText(this, "无法打开: " + e.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }

    // ---------- 下载目录选择 ----------

    private void pickSaveDir() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
                | Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        startActivityForResult(intent, PICK_TREE_CODE);
    }

    private void restoreSaveDir(String saved) {
        if (saved == null || saved.isEmpty()) {
            tvSavePath.setText("下载目录: 未选择（导出时另存为 / 默认下载目录）");
            return;
        }
        try {
            saveTreeUri = Uri.parse(saved);
            tvSavePath.setText("下载目录: " + queryDirName(saveTreeUri));
        } catch (Exception e) {
            saveTreeUri = null;
            tvSavePath.setText("下载目录: 未选择");
        }
    }

    private String queryDirName(Uri treeUri) {
        try {
            Uri doc = DocumentsContract.buildDocumentUriUsingTree(treeUri,
                    DocumentsContract.getTreeDocumentId(treeUri));
            try (android.database.Cursor c = getContentResolver().query(
                    doc, new String[]{android.provider.DocumentsContract.Document.COLUMN_DISPLAY_NAME},
                    null, null, null)) {
                if (c != null && c.moveToFirst()) {
                    return c.getString(0);
                }
            }
        } catch (Exception ignored) { }
        return treeUri.getLastPathSegment();
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (data == null || resultCode != RESULT_OK) return;
        Uri uri = data.getData();
        if (uri == null) return;

        if (requestCode == WRITE_BOOK_CODE) {
            writeBookTo(uri);
        } else if (requestCode == PICK_TREE_CODE) {
            try {
                getContentResolver().takePersistableUriPermission(uri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
            } catch (Exception ignored) { }
            saveTreeUri = uri;
            getPreferences(MODE_PRIVATE).edit().putString("save_tree", uri.toString()).apply();
            tvSavePath.setText("下载目录: " + queryDirName(uri));
            Toast.makeText(this, "下载目录已设置", Toast.LENGTH_SHORT).show();
        }
    }

    // ---------- 状态切换 ----------

    private void setStateIdle() {
        btnParse.setEnabled(true);
        btnExport.setEnabled(false);
        btnCancel.setEnabled(false);
        btnOpenFile.setVisibility(View.GONE);
        progressBar.setProgress(0);
    }

    private void setStateParsing() {
        btnParse.setEnabled(false);
        btnExport.setEnabled(false);
        btnCancel.setEnabled(false);
        tvStatus.setText("正在解析目录...");
        tvNovelInfo.setText("");
    }

    private void setStateParsed() {
        btnParse.setEnabled(true);
        btnExport.setEnabled(currentNovel != null);
        btnCancel.setEnabled(false);
    }

    private void setStateDownloading() {
        btnParse.setEnabled(false);
        btnExport.setEnabled(false);
        btnCancel.setEnabled(true);
        btnOpenFile.setVisibility(View.GONE);
    }
}
