package com.jizhang.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.DatePickerDialog;
import android.app.Dialog;
import android.content.Context;
import android.content.ContentValues;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.media.MediaPlayer;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.MediaStore;
import android.text.InputType;
import android.util.Log;
import android.util.LruCache;
import android.util.TypedValue;
import android.view.ContextThemeWrapper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.CalendarView;
import android.widget.DatePicker;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import android.widget.VideoView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedOutputStream;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.nio.ByteBuffer;
import java.nio.charset.Charset;
import java.nio.charset.CharsetDecoder;
import java.nio.charset.CodingErrorAction;
import java.text.SimpleDateFormat;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Map;
import java.util.Set;
import java.util.TimeZone;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.io.ByteArrayInputStream;
import java.io.StringReader;
import android.util.Xml;
import org.xmlpull.v1.XmlPullParser;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/**
 * 记账本：4 套主题可切换 + 列表视图复用 + 缩略图缓存 + 异步落盘 + 分片首屏。
 * 主题 token 全在 Theme.java，本文件不写死任何颜色/圆角。
 */
public class MainActivity extends Activity {

    private static final String PREFS = "jizhang";
    private static final String KEY = "records";
    private static final String VIEW_YM = "view_ym";
    private static final String IMG_DIR = "images";
    private static final String PERF = "JZPERF";
    private static final int REQ_PICK_IMAGE = 1001;
    private static final int REQ_EXPORT_ZIP = 1002;
    private static final int REQ_EXPORT_CSV = 1003;
    private static final int REQ_IMPORT = 1004;
    private static final int REQ_BG_IMAGE = 1005;
    private static final int REQ_BG_VIDEO = 1006;
    private static final int REQ_RECOG = 1007;
    private static final int REQ_CAMERA = 1009;
    private static final int REQ_BOOK_ICON = 1010;   // 账本自定义图标（相册选图）
    private String pendingIconBook;                  // 正在换图标的那本
    private static final int MAX_IMPORT = 64 * 1024 * 1024;   // 导入文件上限 64MB，防误选大文件 OOM
    private static final long MAX_ENTRY = 16L * 1024 * 1024;  // 单个 zip 条目解压上限，防 zip 炸弹
    private static final long MAX_JSON = 16L * 1024 * 1024;   // data.json 单独上限
    private static final long MAX_IMG_ONE = 8L * 1024 * 1024; // 单张图片上限
    private static final long MAX_IMG_TOTAL = 48L * 1024 * 1024;// 图片总量上限（别把内存撑爆）
    private static final long MAX_TOTAL_OUT = 96L * 1024 * 1024;  // 整个 zip 解压总量上限
    private static final int MAX_ZIP_ENTRIES = 600;           // 扫描的 zip 条目上限
    private static final int MAX_IMGS = 400;                  // 图片个数上限
    private static final int MAX_RECS = 200000;               // 记录条数上限
    private static final double MAX_RATIO = 400d;             // 单条目压缩比上限（炸弹通常 >1000）

    private static final int T_EXPENSE = 0;
    private static final int T_INCOME = 1;
    private static final int SLOT_ROW = 0;
    private static final int SLOT_HEAD = 1;
    private static final int FIRST_PAINT = 26;   // 首屏同步渲染多少条
    private static final int CHUNK = 60;         // 之后每片多少条

    private Theme th;

    private final List<Rec> recs = new ArrayList<>();
    private final List<Slot> slots = new ArrayList<>();

    private String[] catsExp, iconsExp, catsIn, iconsIn;
    private String[][] kwExp, kwInc;     // 账单导入：关键词表（下标即分类下标）

    // 视图
    private TextView monthLabel, heroBalance, pillExp, pillInc, heroMeta, budgetChip, budgetText;
    private View budgetFill, budgetRest;
    private LinearLayout listBox, chipsCol;
    private TextView prevBtn, nextBtn;
    /** 上一个 / 下一个「有记录的月份」（year*12+month，-1 = 该方向没有记录，箭头置灰） */
    private int prevMonthTarget = -1, nextMonthTarget = -1;
    private GradientDrawable rowBg, headerBarBg;
    private ScrollView scrollView;
    private LinearLayout scrollInner;
    private TextView secTitle;
    private FrameLayout railOverlay;

    // 底部导航 / 页面模式
    private static final int NAV_RECORDS = 0, NAV_STATS = 1, NAV_BACKUP = 2, NAV_ME = 3;
    private static final int MODE_AGENDA = 0, MODE_LIST = 1;
    private int navSel = NAV_RECORDS;
    private int mode = MODE_AGENDA;
    private double qMin = -1, qMax = -1;      // 金额筛选（-1 = 不限）
    private int railIndex = -1;        // 日程页当前吸顶的日期段
    private final List<View> railSeats = new ArrayList<>();   // 每个日期段在滚动区里的位置
    private int railLastY = Integer.MIN_VALUE / 2;            // 上次重算吸顶时的 scrollY（节流用）
    /** 吸顶绘制缓存：只有值真的变了才动 View（滚动卡顿的主因是每帧对每个日期段 setTextColor） */
    private int[] railColorCache = new int[0];
    private int[] railVisCache = new int[0];
    private int railOverlayVis = -1, railShownActive = -2, railShownNext = -2;
    private int[] railTops = new int[0];      // 复用：每帧 new int[n] 会给 GC 添麻烦
    private boolean railPaintQueued = false;  // 一帧只算一次（惯性滚动一帧可能来多个 scroll 回调）
    private int rowSeq = 0;            // 极繁主题的行编号
    private Dialog sheetDlg;
    private Rec dlgEditing;
    private Calendar dlgDate;          // 记一笔里的日期
    private boolean selMode;           // 批量选择模式
    private final List<Rec> sel = new ArrayList<>();
    private LinearLayout selBar;
    private TextView selCountLabel, selChip;
    private TextView bookChip;                  // 记录页标题行的账本按钮
    private TextView selAllBtn;                 // 选择条上的「全选 / 取消全选」
    private TextView heroLabel;                 // 顶部「本月结余 / 本月支出 / 本月收入」
    private View heroRoot;
    private static final String BK_DIR = "小账记";   // 下载目录下的子文件夹
    private static volatile String WEEK_TEST = null;  // 自测用：把「本周」临时挪到指定周（null=真实本周）
    private int typeFilter = 1;                 // 默认只显示支出（点「收入」切过去，再点回全部）
    private boolean bgDark = true;              // 自定义背景偏暗？（决定日期文字用白晕还是黑晕）
    private View fabView;
    private FrameLayout bgLayer;
    private ImageView bgImage;

    private Uri camUri;                        // 拍照临时输出的 MediaStore 条目
    private Book bkForFile;                    // 正在写备份文件的那一本（单线程池内使用）
    private VideoView bgVideo;
    private View bgScrim;
    private LinearLayout headBox;      // 明细页的小标题 + 筛选胶囊
    private LinearLayout railCur, railNext;      // 吸顶日期块（当前 / 下一个）
    private TextView railCurDay, railCurWeek, railNextDay, railNextWeek;
    private final List<TextView> railDates = new ArrayList<>();
    private final List<View> railCols = new ArrayList<>();
    private final List<int[]> railSlots = new ArrayList<>();   // 每段的 {日, 周几, 月}

    // 状态
    private int selYear, selMonth;
    private int filterYear = -1;
    private int filterDayOfYear = -1;
    private String query = "";
    private boolean needSort = false;
    private int renderGen = 0;

    // 复用池 & 缓存（按槽位类型分开，renderRange 真的会从池里取，不再只写不读）
    private final ArrayDeque<View> poolRow = new ArrayDeque<>();
    private final ArrayDeque<View> poolHead = new ArrayDeque<>();
    private LruCache<String, Bitmap> thumbs;
    private static final ExecutorService IO = Executors.newSingleThreadExecutor();
    private static volatile long writeSeq = 0;

    // 弹窗状态
    private int dlgType = T_EXPENSE;
    private ImageView dlgThumb;
    private TextView dlgAddBtn, dlgRemoveBtn;
    private String dlgImage;

    // ================= 生命周期 =================

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        th = Theme.get(this);
        long t0 = System.nanoTime();

        catsExp = getResources().getStringArray(R.array.cats);
        iconsExp = getResources().getStringArray(R.array.cat_icons);
        catsIn = getResources().getStringArray(R.array.cats_in);
        iconsIn = getResources().getStringArray(R.array.cat_icons_in);
        int[] kwe = {R.array.kw_cat0, R.array.kw_cat1, R.array.kw_cat2};
        kwExp = new String[kwe.length][];
        for (int i = 0; i < kwe.length; i++) kwExp[i] = getResources().getStringArray(kwe[i]);
        int[] kwi = {R.array.kw_inc0, R.array.kw_inc1, R.array.kw_inc2};
        kwInc = new String[kwi.length][];
        for (int i = 0; i < kwi.length; i++) kwInc[i] = getResources().getStringArray(kwi[i]);

        int cacheKb = (int) (Runtime.getRuntime().maxMemory() / 1024 / 8);
        thumbs = new LruCache<String, Bitmap>(cacheKb) {
            protected int sizeOf(String k, Bitmap b) {
                return Math.max(1, b.getByteCount() / 1024);
            }
        };

        Calendar now = Calendar.getInstance();
        selYear = now.get(Calendar.YEAR);
        selMonth = now.get(Calendar.MONTH);
        // 记住上次看的月份：切主题会 recreate()，回来还在原地，不跳回本月
        int ym = getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt(VIEW_YM, -1);
        if (ym >= 0) {
            int y = ym / 100, m = ym % 100;
            Calendar back = Calendar.getInstance();
            back.set(y, m, 1);
            if (!back.after(now)) {
                selYear = y;
                selMonth = m;
            }
        }

        styleWindow();
        IO.execute(new Runnable() {               // OCR 模型加载放到后台，别卡首屏
            public void run() {
                if (!PpOcr.init(getApplicationContext())) {
                    Log.w(PERF, "ppocr unavailable: " + PpOcr.error());
                }
            }
        });
        load();                                   // 读盘 + 解析 JSON
        FrameLayout rootView = buildRoot();
        setContentView(rootView);                 // 建骨架（不含列表行）
        refresh();                                // 首屏：先渲染前 26 条
        Log.d(PERF, "onCreate build done " + ms(t0) + "ms  recs=" + recs.size());

        // 开机动画：只在冷启动播（切主题 recreate 不重播），自测跑批跳过
        if (savedInstanceState == null) startSplash(rootView);

        // 自测入口：am start ... --es recog <绝对路径>（用于自动化验证 OCR 链路）
        final String rp = getIntent() != null ? getIntent().getStringExtra("recog") : null;
        if (rp != null) {
            findViewById(android.R.id.content).postDelayed(new Runnable() {
                public void run() {
                    File f = new File(rp);
                    if (f.exists()) recognizeBill(Uri.fromFile(f));
                }
            }, 900);
        }

        // 自测入口：am start ... --es bill <账单文件绝对路径>（csv / txt / xlsx 直接导入）
        final String bp = getIntent() != null ? getIntent().getStringExtra("bill") : null;
        if (bp != null) {
            findViewById(android.R.id.content).postDelayed(new Runnable() {
                public void run() {
                    importBillFile(bp);
                }
            }, 900);
        }

        // 自测入口：am start ... --es setbg <图片绝对路径>（把图设成自定义背景，验证透明度/描边）
        final String sbg = getIntent() != null ? getIntent().getStringExtra("setbg") : null;
        if (sbg != null) {
            findViewById(android.R.id.content).postDelayed(new Runnable() {
                public void run() {
                    try {
                        File src = new File(sbg);
                        if (!src.exists()) return;
                        File dst = new File(bgDir(), "selftest.jpg");
                        java.io.InputStream in = new java.io.FileInputStream(src);
                        java.io.OutputStream out = new java.io.FileOutputStream(dst);
                        try {
                            byte[] buf = new byte[8192];
                            int n;
                            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                        } finally {
                            try { in.close(); } catch (Exception ignored) { }
                            try { out.close(); } catch (Exception ignored) { }
                        }
                        p().edit().putString("bg_type", "image")
                                .putString("bg_file", "selftest.jpg").apply();
                        applyBg();
                        refresh();
                        Log.d(PERF, "setbg ok -> " + dst.getAbsolutePath());
                    } catch (Exception e) {
                        Log.w(PERF, "setbg failed: " + e);
                    }
                }
            }, 700);
        }

        // 自测入口：am start ... --es restore <备份zip绝对路径>（走完整恢复流程，验证跨账本往返）
        final String rsp = getIntent() != null ? getIntent().getStringExtra("restore") : null;
        if (rsp != null) {
            findViewById(android.R.id.content).postDelayed(new Runnable() {
                public void run() {
                    try {
                        File rf = new File(rsp);
                        if (!rf.exists() || rf.length() > 200L * 1024 * 1024) {
                            Log.w(PERF, "selftest restore skip, bad file");
                            return;
                        }
                        byte[] data = new byte[(int) rf.length()];
                        java.io.FileInputStream fi = new java.io.FileInputStream(rf);
                        try {
                            int off = 0, n;
                            while (off < data.length
                                    && (n = fi.read(data, off, data.length - off)) > 0) off += n;
                        } finally {
                            try { fi.close(); } catch (Exception ignored) { }
                        }
                        final Backup bk = readBackup(data);
                        if (bk != null) applyRestore(bk, false);
                        Log.d(PERF, "selftest restore n=" + (bk == null ? -1 : bk.recs.size()));
                    } catch (Exception e) {
                        Log.w(PERF, "selftest restore failed: " + e);
                    }
                }
            }, 900);
        }

        // 自测入口：立刻给当前账本写一份自动备份（验证「同一周原地覆盖」）
        if (getIntent() != null && getIntent().getBooleanExtra("autobk", false)) {
            // --es bkweek 2026-09-07：把「本周」临时挪到指定周，用来验证「只留最近 4 周」的裁剪
            String wk = getIntent().getStringExtra("bkweek");
            WEEK_TEST = (wk != null && wk.length() == 10) ? wk : null;
            findViewById(android.R.id.content).postDelayed(new Runnable() {
                public void run() {
                    final Book cb = curBook();
                    final List<Rec> snap = new ArrayList<Rec>(recs);
                    IO.execute(new Runnable() {
                        public void run() {
                            // 不再先删旧文件：删了会让记住的 URI 变孤儿，正是原来每次重建的根因
                            int del = 0;
                            boolean ok = writeAutoBackup(cb, snap);
                            Log.d(PERF, "selftest autobk del=" + del + " ok=" + ok + " n=" + snap.size());
                        }
                    });
                }
            }, 1200);
        }

        installCrashGuard();
        checkCrashBackup();
        findViewById(android.R.id.content).postDelayed(new Runnable() {
            public void run() {
                if (!dead()) gcImages();          // 清掉无引用的孤儿图片
            }
        }, 2500);
        // 空账本 + 有自动备份 → 问要不要读回来（重装后也能找回）
        findViewById(android.R.id.content).postDelayed(new Runnable() {
            public void run() {
                if (!dead()) maybeOfferRestore();
            }
        }, 1200);

        // 自测入口：故意崩溃，验证「崩溃前自动备份」
        if (getIntent() != null && getIntent().getBooleanExtra("crashtest", false)) {
            findViewById(android.R.id.content).postDelayed(new Runnable() {
                public void run() {
                    throw new RuntimeException("crashtest: 故意抛出的异常，用于验证崩溃备份");
                }
            }, 1200);
        }
    }

    // ================= 恶性 bug：关闭前自动备份 =================

    /** 未捕获异常（含 OOM 等 Error）→ 先把数据 zip 落盘，再交给系统默认处理 */
    private static volatile MainActivity CURRENT;          // 崩溃兜底用；避免 handler 闭包强引用旧 Activity
    private static final java.util.concurrent.atomic.AtomicBoolean GUARD_ON =
            new java.util.concurrent.atomic.AtomicBoolean(false);
    private static final java.util.concurrent.atomic.AtomicBoolean CRASH_SAVED =
            new java.util.concurrent.atomic.AtomicBoolean(false);

    private void installCrashGuard() {
        CURRENT = this;
        if (!GUARD_ON.compareAndSet(false, true)) return;   // 全进程只装一次（否则切主题 recreate 会层层叠加）
        final Thread.UncaughtExceptionHandler prev = Thread.getDefaultUncaughtExceptionHandler();
        final Context app = getApplicationContext();
        Thread.setDefaultUncaughtExceptionHandler(new Thread.UncaughtExceptionHandler() {
            public void uncaughtException(Thread th, Throwable e) {
                if (CRASH_SAVED.compareAndSet(false, true)) {      // 同一次崩溃只备份一次
                    final MainActivity a = CURRENT;                 // 只在方法内用，避免闭包持有 Activity
                    List<Rec> snap = new ArrayList<Rec>();
                    try {
                        if (a != null) snap = new ArrayList<Rec>(a.recs);
                    } catch (Throwable ignored) { }
                    String zipPath = null;
                    try {
                        File dir = new File(app.getFilesDir(), "crash");
                        if (!dir.exists()) dir.mkdirs();
                        String stamp = new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.CHINA)
                                .format(new Date());
                        File zip = new File(dir, "crash-" + stamp + ".zip");
                        FileOutputStream fos = new FileOutputStream(zip);
                        try {
                            if (a != null) a.writeBackup(fos, snap);   // 用局部变量调用，别隐式捕获外层 Activity
                        } finally {
                            try { fos.close(); } catch (Exception ignored) { }
                        }
                        zipPath = zip.getAbsolutePath();
                        pruneCrashZips(dir);        // 只留最近 2 份，长期用也不会一直堆积

                        PrintWriter pw = new PrintWriter(new OutputStreamWriter(
                                new FileOutputStream(new File(dir, "last-crash.txt")), "UTF-8"));
                        pw.println("time=" + stamp + " thread=" + th.getName() + " records=" + snap.size());
                        e.printStackTrace(pw);
                        pw.close();

                        // 必须 commit（apply 是异步的，进程马上就没了）
                        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                                .putString("last_crash", zipPath)
                                .putLong("last_crash_ts", System.currentTimeMillis())
                                .putInt("last_crash_n", snap.size())
                                .commit();
                        Log.d(PERF, "crash backup -> " + zipPath);
                    } catch (Throwable ignored) {
                    }
                    try {
                        if (a != null) {
                            a.exportZipSnap(new ArrayList<Rec>(snap), "小账记-崩溃备份-"
                                    + new SimpleDateFormat("yyyyMMdd-HHmm", Locale.CHINA)
                                    .format(new Date()) + ".zip");
                        }
                    } catch (Throwable ignored) {
                    }
                }
                if (prev != null) prev.uncaughtException(th, e);
            }
        });
    }

    /** 崩溃备份只留最近 2 份（文件名带时间戳，按名字倒序即最新） */
    private static void pruneCrashZips(File dir) {
        try {
            File[] fs = dir.listFiles();
            if (fs == null) return;
            List<File> zips = new ArrayList<File>();
            for (File f : fs) {
                if (f.isFile() && f.getName().startsWith("crash-") && f.getName().endsWith(".zip"))
                    zips.add(f);
            }
            if (zips.size() <= 2) return;
            Collections.sort(zips, new Comparator<File>() {
                public int compare(File a, File b) { return b.getName().compareTo(a.getName()); }
            });
            for (int i = 2; i < zips.size(); i++) {
                if (!zips.get(i).delete()) Log.w(PERF, "prune crash zip failed: " + zips.get(i).getName());
            }
        } catch (Exception ignored) { }
    }

    /** 启动时：上次异常退出过就提示（备份已自动落盘，可再导一份到「下载」） */
    private void checkCrashBackup() {
        final String path = p().getString("last_crash", "");
        if (path == null || path.length() == 0) return;
        p().edit().remove("last_crash").commit();   // 先清掉：否则 recreate/重启会重复弹（审查 3-M6）
        final File f = new File(path);
        final int n = p().getInt("last_crash_n", 0);
        final String when = new SimpleDateFormat("MM-dd HH:mm", Locale.CHINA)
                .format(new Date(p().getLong("last_crash_ts", System.currentTimeMillis())));
        findViewById(android.R.id.content).postDelayed(new Runnable() {
            public void run() {
                alert("\uD83D\uDEE1", getString(R.string.crash_title),
                        getString(R.string.crash_msg, when, n, f.getName()),
                        getString(R.string.crash_export), getString(R.string.crash_got_it),
                        new View.OnClickListener() {
                            public void onClick(View v) {
                                final List<Rec> snap = new ArrayList<Rec>(recs);
                                IO.execute(new Runnable() {
                                    public void run() {
                                        final String name = exportZipSnap(snap, "小账记-崩溃备份-"
                                                + new SimpleDateFormat("yyyyMMdd-HHmm", Locale.CHINA)
                                                .format(new Date()) + ".zip");
                                        runOnUiThread(new Runnable() {
                                            public void run() {
                                                Toast.makeText(MainActivity.this,
                                                        name == null ? getString(R.string.backup_failed)
                                                                : getString(R.string.backup_saved_downloads, name),
                                                        Toast.LENGTH_LONG).show();
                                            }
                                        });
                                    }
                                });
                            }
                        }).show();
                p().edit().remove("last_crash").commit();
            }
        }, 1400);
    }

    /** 把一份数据直接写进系统「下载」（返回文件名，失败返回 null） */
    private String exportZipSnap(List<Rec> snap, String name) {
        Uri uri = makeDownloadsUri(name);
        if (uri == null) return null;
        try {
            OutputStream os = getContentResolver().openOutputStream(uri);
            try {
                writeBackup(os, snap);
            } finally {
                try { os.close(); } catch (Exception ignored) { }
            }
            return name;
        } catch (Exception e) {
            Log.w(PERF, "export snap failed: " + e);
            return null;
        }
    }

    // ================= 开机动画（1.5s） =================

    private SplashView splashView;

    /** 冷启动时在根布局最上层盖一层开机动画；自测跑批（带 extra）直接跳过，别挡脚本。 */
    private void startSplash(FrameLayout root) {
        Intent it = getIntent();
        if (it != null && (it.hasExtra("recog") || it.hasExtra("bill") || it.hasExtra("restore")
                || it.hasExtra("setbg") || it.hasExtra("autobk") || it.hasExtra("crashtest")
                || it.getBooleanExtra("nosplash", false))) {
            return;
        }
        splashView = new SplashView(this, th, new SplashView.OnFinish() {
            @Override
            public void onFinish() {
                if (splashView != null && splashView.getParent() instanceof ViewGroup) {
                    ((ViewGroup) splashView.getParent()).removeView(splashView);
                }
                splashView = null;
                styleWindow();          // 交棒：状态栏/导航栏颜色还原成主界面用的
                Log.d(PERF, "splash done");
            }
        });
        // FAB / 底栏有 elevation，会盖过普通 View —— 用 translationZ 把动画层顶到最上
        splashView.setTranslationZ(1000f);
        root.addView(splashView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        // 动画期间状态栏也换成画布色，别在暖沙底色上顶一条橙色
        getWindow().setStatusBarColor(th.canvas);
        getWindow().setNavigationBarColor(th.canvasBottom != 0 ? th.canvasBottom : th.canvas);
        View dv = getWindow().getDecorView();
        int f = dv.getSystemUiVisibility();
        if (isLight(th.canvas)) f |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
        else f &= ~View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
        dv.setSystemUiVisibility(f);
        final int freeze = it != null ? it.getIntExtra("splash_t", -1) : -1;
        splashView.post(new Runnable() {
            @Override
            public void run() {
                if (splashView == null) return;
                if (freeze >= 0) splashView.freezeAt(freeze);   // 调试：钉在某一帧
                else splashView.start();
            }
        });
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (bgVideo != null) {
            try { bgVideo.pause(); } catch (Exception ignored) { }
        }
        flushSave();
    }

    @Override
    protected void onDestroy() {
        // 先收拾资源再 super.onDestroy()：否则可能 WindowLeaked / MediaPlayer 泄漏
        if (splashView != null) { splashView.stop(); splashView = null; }
        try {
            if (sheetDlg != null && sheetDlg.isShowing()) sheetDlg.dismiss();
        } catch (Throwable ignored) { }
        for (View b : undoBars) {                 // 撤消提示条：销毁时摘掉回调与视图
            try { b.removeCallbacks(null); } catch (Throwable ignored) { }
            try {
                if (b.getParent() != null) ((ViewGroup) b.getParent()).removeView(b);
            } catch (Throwable ignored) { }
        }
        undoBars.clear();
        if (bgVideo != null) {
            try { bgVideo.stopPlayback(); } catch (Throwable ignored) { }
            try { bgVideo.suspend(); } catch (Throwable ignored) { }
        }
        flushSave();
        thumbs.evictAll();
        poolRow.clear();
        poolHead.clear();
        if (CURRENT == this) CURRENT = null;      // 崩溃兜底别持有已销毁的实例
        super.onDestroy();
    }

    /** 状态栏图标一律用白色（四套主题的 hero 都是深色/彩色） */
    private void styleWindow() {
        getWindow().setBackgroundDrawable(new ColorDrawable(th.canvas));
        getWindow().setStatusBarColor(th.heroTop);
        getWindow().setNavigationBarColor(th.canvasBottom != 0 ? th.canvasBottom : th.canvas);
        View dv = getWindow().getDecorView();
        int f = dv.getSystemUiVisibility();
        // 顶栏是浅色（软浮雕）时，状态栏图标要转深色，否则白图标看不见
        if (isLight(th.heroTop)) {
            f |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
        } else {
            f &= ~View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            if (isLight(th.canvasBottom != 0 ? th.canvasBottom : th.canvas)) {
                f |= View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
            } else {
                f &= ~View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
            }
        }
        dv.setSystemUiVisibility(f);
    }

    /** 判断颜色明暗：浅色 → 需要深色图标 */
    private static boolean isLight(int c) {
        int r = (c >> 16) & 0xFF, g = (c >> 8) & 0xFF, b = c & 0xFF;
        return (r * 299 + g * 587 + b * 114) / 1000 > 160;
    }

    /** hero 上的半透明叠色：深色 hero 用白，浅色 hero（软浮雕）用黑 */
    private int heroOverlay(int alpha) {
        return isLight(th.heroText) ? ((alpha << 24) | 0xFFFFFF) : (alpha << 24);
    }

    private Context dlgCtx() {
        int style = th.dark
                ? android.R.style.Theme_DeviceDefault_Dialog_Alert
                : android.R.style.Theme_DeviceDefault_Light_Dialog_Alert;
        return new ContextThemeWrapper(this, style);
    }

    private AlertDialog.Builder dialog() {
        return new AlertDialog.Builder(dlgCtx());
    }

    // ================= 界面骨架 =================

    private FrameLayout buildRoot() {
        FrameLayout wrap = new FrameLayout(this);
        wrap.setBackground(Drawables.texture(th.canvas, th.canvasBottom, th.texture,
                th.primary, getResources().getDisplayMetrics().density));

        // 自定义背景层（图片 / 视频）+ 遮罩，垫在所有内容下面
        bgLayer = new FrameLayout(this);
        bgImage = new ImageView(this);
        bgImage.setScaleType(ImageView.ScaleType.CENTER_CROP);
        bgLayer.addView(bgImage, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        bgScrim = new View(this);
        bgLayer.addView(bgScrim, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        wrap.addView(bgLayer, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        applyBg();

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        wrap.addView(col, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // 顶栏装饰线：原始结构感的橙色规格线 / 夜灯的琥珀光线 / 极繁的双色套印条
        if (th.statusLine != Theme.LINE_NONE) {
            View line = new View(this);
            line.setBackground(Drawables.statusLine(th.statusLine, th.primary, th.primaryDeep,
                    (int) (getResources().getDisplayMetrics().density * 3)));
            col.addView(line, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(3)));
        }

        col.addView(hero());

        scrollView = new ScrollView(this);
        scrollView.setClipToPadding(false);
        scrollView.setVerticalScrollBarEnabled(false);
        col.addView(scrollView, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        scrollInner = new LinearLayout(this);
        scrollInner.setOrientation(LinearLayout.VERTICAL);
        scrollInner.setPadding(dp(16), dp(isFlatRows() ? 8 : 12), dp(16), dp(96));
        scrollView.addView(scrollInner);

        headBox = new LinearLayout(this);
        headBox.setOrientation(LinearLayout.VERTICAL);
        scrollInner.addView(headBox);

        LinearLayout secRow = new LinearLayout(this);
        secRow.setOrientation(LinearLayout.HORIZONTAL);
        secRow.setGravity(Gravity.CENTER_VERTICAL);
        secTitle = new TextView(this);
        secTitle.setText(R.string.section_records);
        secTitle.setTextSize(14);
        secTitle.setTypeface(bold());
        secTitle.setTextColor(th.ink);
        secRow.addView(secTitle);

        bookChip = chip("", th.primarySoft, th.primary, 0);
        bookChip.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { showBookSheet(); }
        });
        LinearLayout.LayoutParams bkLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bkLp.leftMargin = dp(8);
        secRow.addView(bookChip, bkLp);

        // 中间留白：把「搜索 / 选择」推到右边
        secRow.addView(new View(this), new LinearLayout.LayoutParams(0, dp(1), 1f));

        TextView search = chip(getString(R.string.search), th.surface, th.ink, th.line);
        search.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { showSearch(); }
        });
        secRow.addView(search);

        selChip = chip(getString(R.string.select), th.surface, th.ink, th.line);
        selChip.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { toggleSelMode(); }
        });
        LinearLayout.LayoutParams scLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        scLp.leftMargin = dp(8);
        secRow.addView(selChip, scLp);
        headBox.addView(secRow, sectionLp());

        chipsCol = new LinearLayout(this);
        chipsCol.setOrientation(LinearLayout.VERTICAL);
        headBox.addView(chipsCol, chipLp());

        listBox = new LinearLayout(this);
        listBox.setOrientation(LinearLayout.VERTICAL);
        scrollInner.addView(listBox, listLp());

        // 日程页的吸顶日期覆盖层（浮在滚动区之上，位置随滚动实时计算）
        railOverlay = new FrameLayout(this);
        railOverlay.setVisibility(View.GONE);
        FrameLayout.LayoutParams rolp = new FrameLayout.LayoutParams(dp(66),
                ViewGroup.LayoutParams.WRAP_CONTENT);
        rolp.gravity = Gravity.TOP | Gravity.START;
        rolp.leftMargin = dp(16);
        railCur = railBlock(true);
        railNext = railBlock(false);
        railOverlay.addView(railCur, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        railOverlay.addView(railNext, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        wrap.addView(railOverlay, rolp);

        scrollView.setOnScrollChangeListener(new View.OnScrollChangeListener() {
            public void onScrollChange(View v, int x, int y, int ox, int oy) {
                if (mode != MODE_AGENDA) return;
                // 节流：滚动量小于 6dp 不重算吸顶日期（像素级抖动没必要重排一遍）
                if (Math.abs(y - railLastY) < dp(6)) return;
                railLastY = y;
                // 一帧只算一次：惯性滚动时同一帧可能来好几个回调，重复算就是白掉帧
                if (railPaintQueued) return;
                railPaintQueued = true;
                scrollView.postOnAnimation(new Runnable() {
                    public void run() {
                        railPaintQueued = false;
                        paintAgenda();
                    }
                });
            }
        });

        col.addView(bottomNav());

        // 批量选择操作条（浮在底部导航上方）
        selBar = new LinearLayout(this);
        selBar.setOrientation(LinearLayout.HORIZONTAL);
        selBar.setGravity(Gravity.CENTER_VERTICAL);
        selBar.setBackgroundColor(th.surface);
        selBar.setElevation(dp(14));
        selBar.setPadding(dp(16), dp(10), dp(16), dp(10));
        selBar.setVisibility(View.GONE);
        selCountLabel = tv("", 12.5f, th.ink, true);
        selBar.addView(selCountLabel, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView allBtn = pillBtn(getString(R.string.select_all), false);
        selAllBtn = allBtn;
        allBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                // 已经全选 → 再点就全部取消
                int total = 0;
                for (int i = 0; i < slots.size(); i++) if (slots.get(i).type == SLOT_ROW) total++;
                if (total > 0 && sel.size() >= total) {
                    sel.clear();
                    rebuildRowsForPick();
                    paintSelBar();
                } else {
                    selectAll();
                }
            }
        });
        TextView delBtn = pillBtn(getString(R.string.act_delete), false);
        delBtn.setTextColor(th.negative);
        LinearLayout.LayoutParams dlp2 = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        dlp2.leftMargin = dp(8);
        delBtn.setLayoutParams(dlp2);
        delBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { deleteSelected(); }
        });
        selBar.addView(allBtn);
        selBar.addView(delBtn);
        FrameLayout.LayoutParams slp2 = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp2.gravity = Gravity.BOTTOM;
        slp2.bottomMargin = dp(59);
        wrap.addView(selBar, slp2);

        fabView = fab();
        wrap.addView(fabView);
        return wrap;
    }

    // ================= 批量删除 =================

    private void toggleSelMode() {
        selMode = !selMode;
        sel.clear();
        if (selBar != null) selBar.setVisibility(selMode ? View.VISIBLE : View.GONE);
        if (fabView != null) fabView.setVisibility(selMode ? View.GONE : View.VISIBLE);
        if (selChip != null) {
            selChip.setText(selMode ? getString(R.string.cancel) : getString(R.string.select));
            selChip.setTextColor(selMode ? th.negative : th.ink);
        }
        poolRow.clear();
        poolHead.clear();
        refresh();
        paintSelBar();
    }

    private void paintSelBar() {
        if (selCountLabel != null) {
            selCountLabel.setText(getString(R.string.selected_n, sel.size()));
        }
        if (selAllBtn != null) {
            int total = visibleRowCount();
            selAllBtn.setText(total > 0 && sel.size() >= total
                    ? getString(R.string.select_none) : getString(R.string.select_all));
        }
    }

    private void toggleSel(Rec r, RowHolder h) {
        if (sel.contains(r)) sel.remove(r); else sel.add(r);
        if (h != null && h.pick != null) paintPick(h.pick, sel.contains(r));
        paintSelBar();
    }

    private void paintPick(TextView pick, boolean on) {
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        if (on) {
            g.setColor(th.primary);
            g.setStroke(dp(2), th.primary);
        } else {
            g.setColor(0x00000000);
            g.setStroke(dp(2), th.line);
        }
        pick.setBackground(g);
        pick.setText(on ? "✓" : "");
        pick.setTextColor(th.onPrimary);
    }

    private void selectAll() {
        sel.clear();
        for (int i = 0; i < slots.size(); i++) {
            Slot s = slots.get(i);
            if (s.type == SLOT_ROW && s.rec != null) sel.add(s.rec);
        }
        rebuildRowsForPick();
        paintSelBar();
    }

    private void rebuildRowsForPick() {
        paintPickTree(listBox);
    }

    /** 行是嵌在「日期段」的右列里的，所以要递归下去找 RowHolder（原来只看 listBox 直接子节点 → 勾选圈不动） */
    private void paintPickTree(ViewGroup g) {
        for (int i = 0; i < g.getChildCount(); i++) {
            View child = g.getChildAt(i);
            Object h = child.getTag(R.id.tag_holder);
            if (h instanceof RowHolder) {
                RowHolder rh = (RowHolder) h;
                if (rh.pick != null && rh.rec != null) paintPick(rh.pick, sel.contains(rh.rec));
            }
            if (child instanceof ViewGroup) paintPickTree((ViewGroup) child);
        }
    }

    private int visibleRowCount() {
        int n = 0;
        for (int i = 0; i < slots.size(); i++) if (slots.get(i).type == SLOT_ROW) n++;
        return n;
    }

    private void deleteSelected() {
        if (sel.isEmpty()) return;
        final List<Rec> victims = new ArrayList<>(sel);
        alert("\uD83D\uDDD1", getString(R.string.del_batch_title, victims.size()),
                getString(R.string.del_msg), getString(R.string.act_delete),
                getString(R.string.cancel), new View.OnClickListener() {
                    public void onClick(View v) {
                        recs.removeAll(victims);
                        for (int i = 0; i < victims.size(); i++) {
                            Rec r = victims.get(i);
                            if (r.img != null && r.img.length() > 0) thumbs.remove(r.img);
                        }
                        needSort = true;
                        saveAsync();
                        toggleSelMode();
                        toastUndo(getString(R.string.toast_deleted_n, victims.size()), new Runnable() {
                            public void run() {
                                recs.addAll(victims);
                                needSort = true;
                                saveAsync();
                                refresh();
                            }
                        });
                    }
                }).show();
    }

    private boolean isFlatRows() {
        return th.rowStyle == Theme.ROW_TABLE || th.rowStyle == Theme.ROW_HAIR;
    }

    private LinearLayout.LayoutParams sectionLp() {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        p.topMargin = dp(isFlatRows() ? 4 : 2);
        return p;
    }

    private LinearLayout.LayoutParams chipLp() {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        p.topMargin = dp(10);
        return p;
    }

    private LinearLayout.LayoutParams listLp() {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        p.topMargin = dp(isFlatRows() ? 6 : 10);
        return p;
    }

    /** 底部导航：日程 / 明细 / 统计 / 备份 / 我的 */
    private View bottomNav() {
        LinearLayout nav = new LinearLayout(this);
        nav.setOrientation(LinearLayout.HORIZONTAL);
        nav.setBackgroundColor(th.surface);
        nav.setElevation(dp(th.rowStyle == Theme.ROW_RISE ? 0 : 10));
        nav.setPadding(0, dp(6), 0, dp(6));
        nav.addView(navItem("\uD83D\uDCCB", R.string.section_records, NAV_RECORDS), navLp());
        nav.addView(navItem("\uD83D\uDCE5", R.string.tab_backup, NAV_BACKUP), navLp());
        nav.addView(navItem("\u2699", R.string.tab_me, NAV_ME), navLp());
        if (th.rowStyle == Theme.ROW_HARD) {
            View top = new View(this);
            top.setBackgroundColor(th.ink);
            LinearLayout outer = new LinearLayout(this);
            outer.setOrientation(LinearLayout.VERTICAL);
            outer.addView(top, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(2)));
            outer.addView(nav, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(58)));
            return outer;
        }
        View hair = new View(this);
        hair.setBackgroundColor(th.line);
        LinearLayout outer = new LinearLayout(this);
        outer.setOrientation(LinearLayout.VERTICAL);
        outer.addView(hair, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(1)));
        outer.addView(nav, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(58)));
        return outer;
    }

    private LinearLayout.LayoutParams navLp() {
        return new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
    }

    private View navItem(String icon, int labelRes, final int target) {
        final LinearLayout item = new LinearLayout(this);
        item.setOrientation(LinearLayout.VERTICAL);
        item.setGravity(Gravity.CENTER);
        TextView ic = new TextView(this);
        ic.setText(icon);
        ic.setTextSize(17);
        ic.setGravity(Gravity.CENTER);
        TextView tx = new TextView(this);
        tx.setText(labelRes);
        tx.setTextSize(10);
        tx.setGravity(Gravity.CENTER);
        item.addView(ic);
        item.addView(tx);
        boolean on = navSel == target;
        tx.setTextColor(on ? th.primary : th.muted);
        ic.setTextColor(on ? th.primary : th.muted);
        if (on) tx.setTypeface(bold());
        item.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { onNav(target); }
        });
        item.setPadding(0, dp(3), 0, dp(3));
        return item;
    }

    private void fabClick() {
        showPlusSheet();
    }

    /** 加号里的动作：记一笔 / 长截图识别 / 换背景 */
    private void showPlusSheet() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.addView(actRow("\u2795", getString(R.string.add_record), th.ink,
                new View.OnClickListener() {
                    public void onClick(View v) {
                        if (sheetDlg != null) sheetDlg.dismiss();
                        showAddDialog(null);
                    }
                }));
        c.addView(actRow("\uD83D\uDD0D", getString(R.string.recog_title), th.ink,
                new View.OnClickListener() {
                    public void onClick(View v) {
                        if (sheetDlg != null) sheetDlg.dismiss();
                        pickRecog();
                    }
                }));
        c.addView(actRow("\uD83D\uDDBC", getString(R.string.bg_title), th.ink,
                new View.OnClickListener() {
                    public void onClick(View v) {
                        if (sheetDlg != null) sheetDlg.dismiss();
                        showBgSheet();
                    }
                }));
        c.addView(actRow(null, getString(R.string.cancel), th.muted,
                new View.OnClickListener() {
                    public void onClick(View v) {
                        if (sheetDlg != null) sheetDlg.dismiss();
                    }
                }));
        sheet("", c).show();
    }

    private View fab() {
        TextView f = new TextView(this);
        f.setText("＋");
        f.setTextSize(26);
        f.setTypeface(bold());
        f.setGravity(Gravity.CENTER);
        f.setTextColor(th.onPrimary);
        if (th.rowStyle == Theme.ROW_HARD) {
            f.setBackground(Drawables.hard(th.primary, th.ink, dp(6), dp(2), dp(3), dp(3),
                    Drawables.withAlpha(th.ink, 80)));
        } else if (th.rowStyle == Theme.ROW_TABLE) {
            f.setBackground(rounded(th.ink, dp(10)));
        } else if (th.rowStyle == Theme.ROW_PILL) {
            f.setBackground(rounded(th.primary, dp(999)));
            f.setElevation(dp(8));
        } else {
            f.setBackground(rounded(th.primary, dp(999)));
            f.setElevation(dp(10));
        }
        f.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { fabClick(); }
        });
        f.setOnLongClickListener(new View.OnLongClickListener() {
            public boolean onLongClick(View v) {          // 长按 = 直接记一笔
                showAddDialog(null);
                return true;
            }
        });
        FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(dp(58), dp(58));
        p.gravity = Gravity.BOTTOM | Gravity.END;
        p.rightMargin = dp(16);
        p.bottomMargin = dp(84);
        f.setLayoutParams(p);
        return f;
    }

    private void onNav(int target) {
        if (target == NAV_RECORDS) {
            scrollView.smoothScrollTo(0, 0);
            return;
        }
        if (target == NAV_STATS) { showStats(); return; }
        if (target == NAV_BACKUP) { showBackupDialog(); return; }
        if (target == NAV_ME) { showThemePicker(); return; }
    }

    // ================= 日程页 =================

    /** 吸顶日期块：超大日期 + 周几·月 */
    private LinearLayout railBlock(boolean isCur) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackgroundColor(th.canvas);
        TextView d = new TextView(this);
        d.setTextSize(34);
        d.setTypeface(numTf());
        d.setLetterSpacing(-0.03f);
        d.setTextColor(th.primary);
        TextView w = new TextView(this);
        w.setTextSize(9.5f);
        w.setLetterSpacing(0.08f);
        w.setTextColor(th.muted);
        box.addView(d);
        box.addView(w);
        if (isCur) { railCurDay = d; railCurWeek = w; } else { railNextDay = d; railNextWeek = w; }
        return box;
    }

    private String weekChar(int dow) {
        String s = getString(R.string.week_chars);
        int i = Math.max(0, Math.min(6, dow - 1));
        return String.valueOf(s.charAt(i));
    }

    /** 一天一段：左窄栏（超大日期）+ 时间线 + 右列条目 */
    private LinearLayout agendaSection(Slot head) {
        LinearLayout sec = new LinearLayout(this);
        sec.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.topMargin = dp(12);
        sec.setLayoutParams(slp);

        LinearLayout rail = new LinearLayout(this);
        rail.setOrientation(LinearLayout.VERTICAL);
        TextView d = tv(String.valueOf(head.cal.get(Calendar.DAY_OF_MONTH)), 32, th.primary, true);
        d.setTypeface(numTf());
        d.setLetterSpacing(-0.02f);
        TextView w = tv(getString(R.string.rail_week_fmt,
                weekChar(head.cal.get(Calendar.DAY_OF_WEEK)),
                head.cal.get(Calendar.MONTH) + 1), 9.5f, th.muted, false);
        w.setLetterSpacing(0.08f);
        styleRailDate(d, w);                 // 设了背景图 → 白字 + 自动描边；否则用主题色
        rail.addView(d);
        rail.addView(w);
        sec.addView(rail, new LinearLayout.LayoutParams(dp(58),
                ViewGroup.LayoutParams.WRAP_CONTENT));

        View line = new View(this);
        line.setBackgroundColor(th.line);
        LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(dp(1),
                ViewGroup.LayoutParams.MATCH_PARENT);
        llp.leftMargin = dp(4);
        llp.rightMargin = dp(11);
        sec.addView(line, llp);

        LinearLayout right = new LinearLayout(this);
        right.setOrientation(LinearLayout.VERTICAL);
        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        TextView cnt = tv(getString(R.string.day_count_fmt, head.count), 11,
                Drawables.withAlpha(th.ink, 165), false);
        styleOnBg(cnt);
        top.addView(cnt, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        double net = head.inc - head.exp;
        TextView tot = tv((net < 0 ? "-" : "+") + money(Math.abs(net)),
                13, net < 0 ? th.ink : th.income, true);
        tot.setTypeface(numTf());
        styleOnBg(tot);
        top.addView(tot);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.bottomMargin = dp(8);
        right.addView(top, tlp);
        sec.addView(right, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        sec.setTag(R.id.tag_holder, right);
        sec.setTag(R.id.tag_kind, Integer.valueOf(SLOT_HEAD));

        railSeats.add(sec);
        railCols.add(rail);
        railDates.add(d);
        railSlots.add(new int[]{head.cal.get(Calendar.DAY_OF_MONTH),
                head.cal.get(Calendar.DAY_OF_WEEK), head.cal.get(Calendar.MONTH) + 1});
        return sec;
    }

    private void renderAgenda() {
        listBox.removeAllViews();
        railSeats.clear();
        railCols.clear();
        railDates.clear();
        railSlots.clear();
        // 视图重建了，吸顶绘制的缓存全部失效
        railColorCache = new int[0];
        railVisCache = new int[0];
        railOverlayVis = -1;
        railShownActive = -2;
        railShownNext = -2;
        rowSeq = 0;
        final int gen = renderGen;
        // 第一遍只建「日期段」（很轻），并记住每一条属于哪个段
        final List<LinearLayout> rights = new ArrayList<LinearLayout>();
        LinearLayout right = null;
        for (int i = 0; i < slots.size(); i++) {
            Slot s = slots.get(i);
            if (s.type == SLOT_HEAD) {
                LinearLayout sec = agendaSection(s);
                listBox.addView(sec);
                right = (LinearLayout) sec.getTag(R.id.tag_holder);
            }
            rights.add(right);
        }
        headBox.setVisibility(View.VISIBLE);
        // 第二遍分片填行：首屏 FIRST_PAINT 条同步，其余每帧 CHUNK 条。
        // 一次性建几百个 View（含缩略图解码）会把主线程卡住 → ANR（审查 S1）
        final int[] cur = new int[]{0};
        Runnable fill = new Runnable() {
            public void run() {
                if (gen != renderGen) return;
                int step = (cur[0] == 0) ? FIRST_PAINT : CHUNK;
                int to = Math.min(cur[0] + step, slots.size());
                for (int i = cur[0]; i < to; i++) {
                    Slot s = slots.get(i);
                    if (s.type == SLOT_HEAD) continue;
                    LinearLayout box = rights.get(i);
                    if (box == null) continue;
                    View row = newRowView();
                    bindRow(row, s);
                    box.addView(row);
                }
                cur[0] = to;
                paintAgendaSoon();
                if (to < slots.size()) listBox.post(this);
            }
        };
        fill.run();
    }

    /** 行分片填完后要重算吸顶/渐变位置（段的顶部会随行数变化） */
    private void paintAgendaSoon() {
        if (railCols.isEmpty()) {
            railOverlay.setVisibility(View.GONE);
            return;
        }
        listBox.post(new Runnable() {
            public void run() { paintAgenda(); }
        });
    }

    /**
     * 吸顶：当前日期固定在滚动区顶部，被下一天从下方顶出；
     * 颜色：每段日期离吸顶位越近越接近主色（滚动渐变）。
     */
    private void paintAgenda() {
        if (railOverlay == null || scrollView == null) return;
        int n = railSeats.size();
        if (n == 0) { setRailOverlayVis(View.GONE); return; }
        if (railColorCache.length != n) {
            railColorCache = new int[n];
            railVisCache = new int[n];
            java.util.Arrays.fill(railVisCache, -1);
        }
        if (railTops.length != n) railTops = new int[n];
        int svTop = scrollView.getTop();
        if (railOverlay.getTranslationY() != svTop) railOverlay.setTranslationY(svTop);
        int base = scrollView.getTop() - scrollView.getScrollY() + listBox.getTop();
        float win = dp(420);

        int active = -1;
        int[] tops = railTops;
        for (int i = 0; i < n; i++) {
            tops[i] = railSeats.get(i).getTop() + base;
            float p = 1f - clamp01((tops[i] - svTop) / win);
            int c = railDateColor(p);
            if (railColorCache[i] != c) {          // 颜色没变就别碰 View（setTextColor 会重绘文字）
                railDates.get(i).setTextColor(c);
                railColorCache[i] = c;
            }
            if (tops[i] <= svTop + 1) active = i;
        }
        if (active < 0) {
            setRailOverlayVis(View.GONE);
            for (int i = 0; i < n; i++) setRailColVis(i, View.VISIBLE);
            return;
        }

        int railH = railCur.getHeight();
        if (railH <= 0) {
            railCur.measure(View.MeasureSpec.makeMeasureSpec(dp(66), View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
            railH = railCur.getMeasuredHeight();
        }
        if (railH <= 0) railH = dp(62);

        int next = (active + 1 < n) ? active + 1 : -1;
        int push = 0;
        if (next >= 0) {
            int nt = tops[next];
            if (nt < svTop + railH) push = nt - (svTop + railH);
        }

        if (active != railShownActive) {           // 文本只在换日期段时才重设
            int[] a = railSlots.get(active);
            railCurDay.setText(String.valueOf(a[0]));
            railCurWeek.setText(getString(R.string.rail_week_fmt, weekChar(a[1]), a[2]));
            railCurDay.setTextColor(railHeadColor());
            railShownActive = active;
        }

        boolean pushing = push < -2 && next >= 0;
        if (pushing) {
            if (next != railShownNext) {
                int[] b = railSlots.get(next);
                railNextDay.setText(String.valueOf(b[0]));
                railNextWeek.setText(getString(R.string.rail_week_fmt, weekChar(b[1]), b[2]));
                railNextDay.setTextColor(railHeadColor());
                railShownNext = next;
            }
            if (railNext.getVisibility() != View.VISIBLE) railNext.setVisibility(View.VISIBLE);
            railCur.setTranslationY(push);
            railNext.setTranslationY(push + railH);
        } else {
            if (railNext.getVisibility() != View.GONE) railNext.setVisibility(View.GONE);
            railCur.setTranslationY(0);
        }
        boolean showOverlay = tops[active] < svTop - 1;
        setRailOverlayVis(showOverlay ? View.VISIBLE : View.GONE);
        // 吸顶时把列表里同一段的日期列一起藏掉：否则"往上滚出半截的日期"会和吸顶层同时可见，
        // 屏幕上出现两个一样的日期（用户 2026-10-27 反馈）
        for (int i = 0; i < n; i++) {
            boolean hide = showOverlay && (i == active || (pushing && i == next));
            setRailColVis(i, hide ? View.INVISIBLE : View.VISIBLE);
        }
    }

    /** 只在可见性真的变化时才调 setVisibility（滚动时每帧对 31 个列调用会掉帧） */
    private void setRailColVis(int i, int vis) {
        if (i < railVisCache.length && railVisCache[i] == vis) return;
        railCols.get(i).setVisibility(vis);
        if (i < railVisCache.length) railVisCache[i] = vis;
    }

    private void setRailOverlayVis(int vis) {
        if (railOverlayVis == vis) return;
        railOverlay.setVisibility(vis);
        railOverlayVis = vis;
    }

    private static float clamp01(float v) {
        return v < 0 ? 0f : (v > 1 ? 1f : v);
    }

    /** 日期文字颜色：没背景图走主题渐变，有背景图走白色（配描边） */
    private int railDateColor(float p) {
        return bgOn() ? blend(0x8CFFFFFF, 0xFFFFFFFF, p) : blend(th.muted, th.primary, p);
    }

    private int railHeadColor() {
        return bgOn() ? 0xFFFFFFFF : th.primary;
    }

    private int blend(int a, int b, float p) {
        p = clamp01(p);
        int ar = (a >> 16) & 0xFF, ag = (a >> 8) & 0xFF, ab = a & 0xFF;
        int br = (b >> 16) & 0xFF, bg = (b >> 8) & 0xFF, bb = b & 0xFF;
        return 0xFF000000
                | ((int) (ar + (br - ar) * p) << 16)
                | ((int) (ag + (bg - ag) * p) << 8)
                | (int) (ab + (bb - ab) * p);
    }

    private View hero() {
        LinearLayout hero = new LinearLayout(this);
        hero.setOrientation(LinearLayout.VERTICAL);
        hero.setBackground(heroBg());
        heroRoot = hero;
        hero.setPadding(dp(18), dp(16), dp(18), dp(32));

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);

        prevBtn = arrow(getString(R.string.arrow_left));
        prevBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { jumpToMonth(prevMonthTarget); }
        });
        row.addView(prevBtn);

        monthLabel = new TextView(this);
        monthLabel.setTextSize(14);
        monthLabel.setTypeface(bold());
        monthLabel.setTextColor(th.heroText);
        monthLabel.setPadding(dp(4), dp(4), dp(4), dp(4));
        monthLabel.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { backToThisMonth(); }
        });
        row.addView(monthLabel);

        nextBtn = arrow(getString(R.string.arrow_right));
        nextBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { jumpToMonth(nextMonthTarget); }
        });
        row.addView(nextBtn);
        row.addView(new View(this), new LinearLayout.LayoutParams(0, dp(1), 1f));

        TextView statsChip = heroChip(getString(R.string.tab_stats));
        statsChip.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { showStats(); }
        });
        LinearLayout.LayoutParams sclp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sclp.rightMargin = dp(6);
        row.addView(statsChip, sclp);

        TextView themeChip = heroChip(getString(R.string.theme));
        themeChip.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { showThemePicker(); }
        });
        row.addView(themeChip);

        budgetChip = heroChip(null);
        budgetChip.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { showBudgetDialog(); }
        });
        LinearLayout.LayoutParams bclp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bclp.leftMargin = dp(6);
        row.addView(budgetChip, bclp);
        hero.addView(row);

        heroLabel = new TextView(this);
        heroLabel.setText(R.string.month_balance);
        heroLabel.setTextSize(13);
        heroLabel.setTextColor(th.heroTextDim);
        LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        llp.topMargin = dp(12);
        hero.addView(heroLabel, llp);

        heroBalance = new TextView(this);
        heroBalance.setTextSize(38);
        heroBalance.setTypeface(bold());
        heroBalance.setTextColor(th.heroText);
        hero.addView(heroBalance);

        LinearLayout pills = new LinearLayout(this);
        pills.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        plp.topMargin = dp(12);
        pillExp = pill();
        pillInc = pill();
        // 支出 / 收入 = 筛选按钮：点一下只看那一类，再点回到全部（跨月份保持）
        pillExp.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                typeFilter = (typeFilter == 1) ? 0 : 1;
                refresh();
            }
        });
        pillInc.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                typeFilter = (typeFilter == 2) ? 0 : 2;
                refresh();
            }
        });
        pills.addView(pillExp);
        LinearLayout.LayoutParams gap = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        gap.leftMargin = dp(8);
        pills.addView(pillInc, gap);
        hero.addView(pills, plp);

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setBackground(rounded(heroOverlay(48), 4));
        budgetFill = new View(this);
        budgetFill.setBackground(rounded(th.heroText, 4));
        budgetRest = new View(this);
        bar.addView(budgetFill, new LinearLayout.LayoutParams(0, dp(6), 1f));
        bar.addView(budgetRest, new LinearLayout.LayoutParams(0, dp(6), 0f));
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(6));
        blp.topMargin = dp(14);
        hero.addView(bar, blp);

        budgetText = new TextView(this);
        budgetText.setTextSize(11);
        budgetText.setTextColor(th.heroTextDim);
        LinearLayout.LayoutParams btlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        btlp.topMargin = dp(7);
        hero.addView(budgetText, btlp);

        heroMeta = new TextView(this);
        heroMeta.setTextSize(11);
        heroMeta.setTextColor(th.heroTextDim);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.topMargin = dp(8);
        hero.addView(heroMeta, tlp);

        return hero;
    }

    private GradientDrawable heroBg() {
        if (bgOn()) {
            // 有自定义背景：半透明 + 往下渐隐，让背景图透出来（顶部 62% → 底部全透）
            int base = th.heroTop & 0x00FFFFFF;
            GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                    new int[]{base | 0x9E000000, base | 0x57000000, base});
            float r = dp(th.rHero);
            g.setCornerRadii(new float[]{0, 0, 0, 0, r, r, r, r});
            return g;
        }
        GradientDrawable g;
        if (th.heroGradient) {
            g = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                    new int[]{th.heroTop, th.heroBottom});
        } else {
            g = new GradientDrawable();
            g.setColor(th.heroTop);
        }
        float r = dp(th.rHero);
        g.setCornerRadii(new float[]{0, 0, 0, 0, r, r, r, r});
        return g;
    }

    /** 是否设了自定义背景（图片或视频，且文件还在） */
    private boolean bgOn() {
        try {
            String type = bgType();
            return !"none".equals(type) && new File(bgDir(), bgName()).exists();
        } catch (Exception e) {
            return false;
        }
    }

    /** 采样背景亮度：亮背景 → 日期用黑晕；暗背景 → 白晕（贴在图上也能看清） */
    private void probeBgBrightness(Bitmap b) {
        if (b == null) return;
        try {
            int w = b.getWidth(), h = b.getHeight();
            int sx = Math.max(1, w / 24), sy = Math.max(1, h / 24);
            long sum = 0;
            int n = 0;
            for (int y = 0; y < h; y += sy) {
                for (int x = 0; x < w; x += sx) {
                    int c = b.getPixel(x, y);
                    sum += (int) (0.299 * ((c >> 16) & 255) + 0.587 * ((c >> 8) & 255)
                            + 0.114 * (c & 255));
                    n++;
                }
            }
            if (n > 0) bgDark = (sum / n) < 150;
        } catch (Exception ignored) {
        }
    }

    /** 日期栏：设了背景图就全透明 + 自动描边；没设就用主题色 */
    private void styleRailDate(TextView big, TextView small) {
        boolean on = bgOn();
        int halo = bgDark ? 0xFFFFFFFF : 0xE6000000;
        if (big != null) {
            if (on) {
                big.setTextColor(0xFFFFFFFF);
                big.setShadowLayer(Math.max(2f, dp(3)), 0f, dp(1), halo);
            } else {
                big.setTextColor(th.primary);
                big.setShadowLayer(0f, 0f, 0f, 0);
            }
        }
        if (small != null) {
            if (on) {
                small.setTextColor(0xE6FFFFFF);
                small.setShadowLayer(Math.max(2f, dp(2)), 0f, dp(1), halo);
            } else {
                small.setTextColor(th.muted);
                small.setShadowLayer(0f, 0f, 0f, 0);
            }
        }
    }

    /** 贴在背景图上的次要文字：有背景图时按亮度选浅色/深色并加描边（否则保持主题色） */
    private void styleOnBg(TextView t) {
        if (t == null || !bgOn()) return;
        if (bgDark) {
            t.setTextColor(0xF2FFFFFF);
            t.setShadowLayer(Math.max(2f, dp(2)), 0f, dp(1), 0xCC000000);
        } else {
            t.setTextColor(0xE6000000);
            t.setShadowLayer(Math.max(2f, dp(2)), 0f, dp(1), 0xE6FFFFFF);
        }
    }

    /** 支出 / 收入：选中那颗变实心高亮 */
    private void paintPills() {
        stylePill(pillExp, typeFilter == 1);
        stylePill(pillInc, typeFilter == 2);
    }

    private void stylePill(TextView t, boolean on) {
        if (t == null) return;
        if (on) {
            // 选中：实心底 + 主题色描边 + 加粗 + 抬起来，任何主题都一眼看得出
            GradientDrawable g = rounded(th.heroText, min(14, th.rChip + 2));
            g.setStroke(dp(2), th.heroTop);
            t.setBackground(g);
            t.setTextColor(th.heroTop);
            t.setTypeface(bold());
            t.setElevation(dp(4));
        } else {
            t.setBackground(rounded(heroOverlay(40), min(14, th.rChip + 2)));
            t.setTextColor(th.heroTextDim);          // 未选中压暗，衬托选中那颗
            t.setTypeface(Typeface.DEFAULT);
            t.setElevation(0);
        }
    }

    private TextView arrow(String s) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(22);
        t.setTypeface(bold());
        t.setTextColor(th.heroText);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(6), dp(2), dp(6), dp(6));
        t.setBackground(rounded(heroOverlay(40), min(10, th.rChip)));
        return t;
    }

    private TextView heroChip(String text) {
        TextView t = new TextView(this);
        if (text != null) t.setText(text);
        t.setTextSize(12);
        t.setTypeface(bold());
        t.setTextColor(th.heroText);
        t.setGravity(Gravity.CENTER);
        t.setBackground(rounded(heroOverlay(56), min(12, th.rChip)));
        t.setPadding(dp(12), dp(7), dp(12), dp(7));
        return t;
    }

    private TextView pill() {
        TextView t = new TextView(this);
        t.setTextSize(12.5f);
        t.setTypeface(bold());
        t.setTextColor(th.heroText);
        t.setGravity(Gravity.CENTER);
        t.setBackground(rounded(heroOverlay(44), min(14, th.rChip + 2)));
        t.setPadding(dp(12), dp(8), dp(12), dp(8));
        return t;
    }

    // ================= 刷新 =================

    private void refresh() {
        long t0 = System.nanoTime();
        if (needSort) {
            sortDesc();
            needSort = false;
        }

        Calendar now = Calendar.getInstance();
        double exp = 0, inc = 0;
        int count = 0;
        slots.clear();

        // 一次遍历同时算汇总 + 日小计 + 生成槽位
        int lastDay = Integer.MIN_VALUE;
        double dExp = 0, dInc = 0;
        int dCount = 0;
        List<Slot> pending = slots;

        final String cbk = curBookId();
        for (Rec r : recs) {
            if (!cbk.equals(r.book)) continue;       // 各账本内容完全独立
            if (!inSelectedMonth(r)) continue;
            count++;
            if (r.type == T_INCOME) inc += r.amount; else exp += r.amount;
            if (filterYear >= 0 && !matchesDayFilter(r)) continue;
            if (!matchQuery(r)) continue;
            if (typeFilter == 1 && r.type == T_INCOME) continue;    // 只看支出
            if (typeFilter == 2 && r.type != T_INCOME) continue;    // 只看收入

            Calendar rc = of(r.ts);
            int k = rc.get(Calendar.YEAR) * 1000 + rc.get(Calendar.DAY_OF_YEAR);
            if (k != lastDay) {
                if (lastDay != Integer.MIN_VALUE) {
                    Slot prev = pending.get(pending.size() - dCount - 1);
                    prev.exp = dExp;
                    prev.inc = dInc;
                    prev.count = dCount;
                }
                Slot h = new Slot();
                h.type = SLOT_HEAD;
                h.cal = rc;
                pending.add(h);
                lastDay = k;
                dExp = 0;
                dInc = 0;
                dCount = 0;
            }
            if (r.type == T_INCOME) dInc += r.amount; else dExp += r.amount;
            dCount++;
            Slot s = new Slot();
            s.type = SLOT_ROW;
            s.rec = r;
            s.cal = rc;
            pending.add(s);
        }
        if (lastDay != Integer.MIN_VALUE && dCount > 0) {
            Slot prev = pending.get(pending.size() - dCount - 1);
            prev.exp = dExp;
            prev.inc = dInc;
            prev.count = dCount;
        }

        // —— hero 汇总 ——
        int shown = 0;
        for (int i = 0; i < slots.size(); i++) if (slots.get(i).type == SLOT_ROW) shown++;
        if (heroRoot != null) heroRoot.setBackground(heroBg());
        if (railCur != null) railCur.setBackgroundColor(bgOn() ? 0x00000000 : th.canvas);
        if (railNext != null) railNext.setBackgroundColor(bgOn() ? 0x00000000 : th.canvas);
        styleRailDate(railCurDay, railCurWeek);
        styleRailDate(railNextDay, railNextWeek);
        paintPills();
        paintBookChip();
        monthLabel.setText(getString(R.string.month_fmt, selYear, selMonth + 1));
        boolean isCurrent = (selYear == now.get(Calendar.YEAR)
                && selMonth == now.get(Calendar.MONTH));
        // 月份箭头只指向「有记录的月份」：该方向没有记录的月份直接置灰不可点
        java.util.TreeSet<Integer> months = monthsWithRecords();
        int curM = selYear * 12 + selMonth;
        Integer pv = months.lower(curM);
        Integer nx = months.higher(curM);
        prevMonthTarget = pv == null ? -1 : pv;
        nextMonthTarget = nx == null ? -1 : nx;
        prevBtn.setEnabled(pv != null);
        prevBtn.setAlpha(pv != null ? 1f : 0.35f);
        nextBtn.setEnabled(nx != null);
        nextBtn.setAlpha(nx != null ? 1f : 0.35f);

        double balance = inc - exp;
        if (typeFilter == 0) {
            heroLabel.setText(R.string.month_balance);
            heroBalance.setText((balance < 0 ? "-" : "")
                    + getString(R.string.amount_fmt, money(Math.abs(balance))));
        } else {
            boolean incOnly = typeFilter == 2;
            heroLabel.setText(incOnly ? R.string.month_income : R.string.month_expense);
            heroBalance.setText(getString(R.string.amount_fmt, money(incOnly ? inc : exp)));
        }
        pillExp.setText(getString(R.string.pill_fmt, getString(R.string.type_expense), money(exp)));
        pillInc.setText(getString(R.string.pill_fmt, getString(R.string.type_income), money(inc)));
        paintPills();

        double budget = getBudget();
        int vis = budget > 0 ? View.VISIBLE : View.GONE;
        ((View) budgetFill.getParent()).setVisibility(vis);
        budgetText.setVisibility(vis);
        budgetChip.setText(budget > 0
                ? getString(R.string.pill_fmt, getString(R.string.budget), money(budget))
                : getString(R.string.budget));
        if (budget > 0) {
            double left = budget - exp;
            budgetText.setText(left >= 0
                    ? getString(R.string.budget_left_fmt, money(budget), money(left))
                    : getString(R.string.budget_over_fmt, money(budget), money(-left)));
            float pct = (float) Math.min(1.0, exp / budget);
            budgetFill.setBackground(rounded(left >= 0 ? th.onPrimary : 0xFFFFC9C9, 4));
            ((LinearLayout.LayoutParams) budgetFill.getLayoutParams()).weight = Math.max(0.001f, pct);
            ((LinearLayout.LayoutParams) budgetRest.getLayoutParams()).weight = Math.max(0.001f, 1 - pct);
            budgetFill.requestLayout();
        }

        if (isCurrent) {
            double tExp = 0, tInc = 0;
            int tCount = 0;
            final String tbk = curBookId();                 // 「今天」也只算当前账本
            for (Rec r : recs) {
                if (!tbk.equals(r.book)) continue;
                if (!sameDay(of(r.ts), now)) continue;
                if (typeFilter == 1 && r.type == T_INCOME) continue;
                if (typeFilter == 2 && r.type != T_INCOME) continue;
                if (r.type == T_INCOME) tInc += r.amount; else tExp += r.amount;
                tCount++;
            }
            if (typeFilter == 2) {
                heroMeta.setText(getString(R.string.today_inc_only_fmt, money(tInc), tCount));
            } else {
                heroMeta.setText(typeFilter == 0 && tInc > 0
                        ? getString(R.string.today_line_income_fmt, money(tExp), money(tInc), tCount)
                        : getString(R.string.today_line_fmt, money(tExp), tCount));
            }
        } else {
            Calendar sel = Calendar.getInstance();
            sel.set(selYear, selMonth, 1);
            int days = sel.getActualMaximum(Calendar.DAY_OF_MONTH);
            double tot = typeFilter == 2 ? inc : exp;
            heroMeta.setText(getString(R.string.month_line_fmt, typeFilter == 0 ? count : shown,
                    money(days > 0 ? tot / days : 0)));
        }

        // —— 筛选芯片 ——
        chipsCol.removeAllViews();
        if (filterYear >= 0) {
            TextView dayChip = chip(getString(R.string.filter_on_fmt,
                    monthOfDay(filterDayOfYear), dayOfDay(filterDayOfYear)), th.primarySoft, th.primary, 0);
            dayChip.setText(dayChip.getText() + "   ×");
            dayChip.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    filterYear = -1;
                    filterDayOfYear = -1;
                    refresh();
                }
            });
            chipsCol.addView(dayChip);
        }
        if (query.length() > 0) {
            TextView qChip = chip(getString(R.string.search_on_fmt, query), th.primarySoft, th.primary, 0);
            qChip.setText(qChip.getText() + "   ×");
            qChip.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    query = "";
                    refresh();
                }
            });
            LinearLayout.LayoutParams qlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            qlp.topMargin = chipsCol.getChildCount() > 0 ? dp(8) : 0;
            chipsCol.addView(qChip, qlp);
        }
        if (qMin >= 0 || qMax >= 0) {
            TextView aChip = chip(getString(R.string.search_amount_chip, amountExpr()),
                    th.primarySoft, th.primary, 0);
            aChip.setText(aChip.getText() + "   ×");
            aChip.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    qMin = -1;
                    qMax = -1;
                    refresh();
                }
            });
            LinearLayout.LayoutParams alp3 = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            alp3.topMargin = chipsCol.getChildCount() > 0 ? dp(8) : 0;
            chipsCol.addView(aChip, alp3);
        }

        // —— 列表：复用 + 分片 ——
        renderGen++;
        if (slots.isEmpty()) {
            recycleAll();
            railOverlay.setVisibility(View.GONE);
            listBox.addView(emptyView());
            Log.d(PERF, "refresh " + ms(t0) + "ms slots=0 (empty)  recs=" + recs.size());
            return;
        }
        headBox.setVisibility(View.VISIBLE);
        renderAgenda();
        Log.d(PERF, "refresh " + ms(t0) + "ms slots=" + slots.size() + " (merged)");
        return;
    }

    private class ChunkRenderer implements Runnable {
        private final int gen;
        private final int from;

        ChunkRenderer(int gen, int from) {
            this.gen = gen;
            this.from = from;
        }

        public void run() {
            if (gen != renderGen) return;
            int to = Math.min(from + CHUNK, slots.size());
            long t0 = System.nanoTime();
            renderRange(from, to);
            trimTail(to);
            Log.d(PERF, "chunk " + from + "-" + to + " " + ms(t0) + "ms");
            if (to < slots.size()) {
                listBox.post(new ChunkRenderer(gen, to));
            }
        }
    }

    /** 只处理 [from,to) 这些槽位：类型对得上就复绑，对不上从池里换 */
    private void renderRange(int from, int to) {
        for (int i = from; i < to; i++) {
            Slot s = slots.get(i);
            View child = i < listBox.getChildCount() ? listBox.getChildAt(i) : null;
            if (child != null && kindOf(child) != s.type) {
                // 类型对不上：按「它自己的类型」回收到对应池子（不是按槽位类型）
                int ck = kindOf(child);
                listBox.removeViewAt(i);
                if (ck == SLOT_ROW) {
                    if (poolRow.size() < 160) poolRow.add(child);
                } else if (ck == SLOT_HEAD && poolHead.size() < 80) {
                    poolHead.add(child);
                }
                child = null;
            }
            if (child == null) {
                ArrayDeque<View> pool = s.type == SLOT_ROW ? poolRow : poolHead;
                View recycled = pool.poll();
                child = recycled != null ? recycled
                        : (s.type == SLOT_ROW ? newRowView() : newHeadView());
                listBox.addView(child, i);
            }
            if (s.type == SLOT_ROW) bindRow(child, s); else bindHead(child, s);
        }
    }

    private static int kindOf(View v) {
        Object k = v.getTag(R.id.tag_kind);
        return k instanceof Integer ? (Integer) k : -1;
    }

    private void trimTail(int keep) {
        while (listBox.getChildCount() > keep) {
            int last = listBox.getChildCount() - 1;
            View v = listBox.getChildAt(last);
            int kind = kindOf(v);
            listBox.removeViewAt(last);
            if (kind == SLOT_ROW) {
                if (poolRow.size() < 160) poolRow.add(v);
            } else if (kind == SLOT_HEAD) {
                if (poolHead.size() < 80) poolHead.add(v);
            }
        }
    }

    private void recycleAll() {
        trimTail(0);
    }

    private Typeface numTf() {
        String f = th.numFamily();
        if (f == null) return Typeface.DEFAULT_BOLD;
        return Typeface.create(f, Typeface.BOLD);
    }

    private View newRowView() {
        RowHolder h = new RowHolder();
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);

        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);

        // ① 批量选择勾选圈
        if (selMode) {
            h.pick = new TextView(this);
            h.pick.setTextSize(13);
            h.pick.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(dp(24), dp(24));
            plp.rightMargin = dp(9);
            // 圆圈本身也能点（整行可点之外的第二条路，避免有的机型点不中）
            h.pick.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    Object o = ((View) v.getParent()).getTag(R.id.tag_holder);
                    if (o instanceof RowHolder) {
                        RowHolder rh = (RowHolder) o;
                        if (rh.rec != null) toggleSel(rh.rec, rh);
                    }
                }
            });
            card.addView(h.pick, plp);
        }

        // ② 行编号（编辑式极繁的印刷感）
        if (th.rowNumbers) {
            h.no = new TextView(this);
            h.no.setTextSize(10);
            h.no.setTypeface(numTf());
            h.no.setTextColor(th.muted);
            h.no.setGravity(Gravity.TOP | Gravity.START);
            card.addView(h.no, new LinearLayout.LayoutParams(dp(20),
                    ViewGroup.LayoutParams.WRAP_CONTENT));
        }

        int iconSize = (th.iconStyle == Theme.ICON_OUTLINE || th.iconStyle == Theme.ICON_INSET) ? 32 : 42;
        h.icon = new TextView(this);
        h.icon.setTextSize(iconSize > 36 ? 19 : 15);
        h.icon.setGravity(Gravity.CENTER);
        card.addView(h.icon, new LinearLayout.LayoutParams(dp(iconSize), dp(iconSize)));

        LinearLayout mid = new LinearLayout(this);
        mid.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        mlp.leftMargin = dp(th.rowStyle == Theme.ROW_TABLE || th.rowStyle == Theme.ROW_HAIR ? 9 : 12);
        card.addView(mid, mlp);

        h.name = new TextView(this);
        h.name.setTextSize(th.rowStyle == Theme.ROW_HAIR ? 15f : 15.5f);
        h.name.setTextColor(th.ink);
        h.name.setTypeface(bold());
        if (th.rowStyle == Theme.ROW_HAIR) h.name.setLetterSpacing(0.08f);
        mid.addView(h.name);

        h.note = new TextView(this);
        h.note.setTextSize(12);
        h.note.setTextColor(th.muted);
        h.note.setSingleLine(true);
        h.note.setVisibility(View.GONE);
        LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        nlp.topMargin = dp(2);
        mid.addView(h.note, nlp);

        h.thumb = new ImageView(this);
        h.thumb.setScaleType(ImageView.ScaleType.CENTER_CROP);
        h.thumb.setClipToOutline(true);
        h.thumb.setBackground(rounded(th.field, 12));
        h.thumb.setVisibility(View.GONE);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(dp(48), dp(48));
        tlp.leftMargin = dp(8);
        card.addView(h.thumb, tlp);

        LinearLayout right = new LinearLayout(this);
        right.setOrientation(LinearLayout.VERTICAL);
        right.setGravity(Gravity.END);
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rlp.leftMargin = dp(8);
        card.addView(right, rlp);

        h.amount = new TextView(this);
        h.amount.setTextSize(16);
        h.amount.setTypeface(numTf());
        h.amount.setGravity(Gravity.END);
        if (th.rowStyle == Theme.ROW_HARD) {
            // 套印错位：蓝色偏移重影
            h.amount.setShadowLayer(0.6f, 1.1f, 0, 0x8C1B3BFF);
        }
        right.addView(h.amount);

        h.time = new TextView(this);
        h.time.setTextSize(11);
        h.time.setTextColor(th.muted);
        h.time.setGravity(Gravity.END);
        right.addView(h.time);

        // ② 行形态：表格 / 发丝线 / 硬投影 / 胶囊 / 高光浮起 / 圆角卡片
        switch (th.rowStyle) {
            case Theme.ROW_TABLE:
                card.setBackground(Drawables.rules(0, th.line, false, true, th.dashedRule, 0));
                card.setPadding(dp(2), dp(11), dp(2), dp(11));
                clp.bottomMargin = 0;
                break;
            case Theme.ROW_HAIR:
                card.setBackground(Drawables.rules(0, th.line, false, true, false, 0));
                card.setPadding(dp(2), dp(12), dp(2), dp(12));
                clp.bottomMargin = 0;
                break;
            case Theme.ROW_HARD:
                card.setBackground(Drawables.hard(th.surface, th.ink, dp(th.rCard), dp(2),
                        dp(3), dp(3), Drawables.withAlpha(th.ink, 46)));
                card.setPadding(dp(11), dp(11), dp(11), dp(11));
                clp.bottomMargin = dp(12);
                break;
            case Theme.ROW_PILL:
                GradientDrawable pill = rounded(th.surface, 999);
                pill.setStroke(dp(1), th.line);
                card.setBackground(pill);
                card.setElevation(dp(7));
                card.setPadding(dp(14), dp(11), dp(16), dp(11));
                clp.bottomMargin = dp(12);
                break;
            case Theme.ROW_RISE:
                card.setBackground(Drawables.lift(th.surface, dp(th.rCard),
                        Drawables.withAlpha(0xFFFFFF, 14), Drawables.withAlpha(0xFFFFFF, 10)));
                card.setElevation(dp(8));
                card.setPadding(dp(14), dp(12), dp(14), dp(12));
                clp.bottomMargin = dp(11);
                break;
            default:
                GradientDrawable c = rounded(th.surface, th.rCard);
                if (!"depth".equals(th.id)) c.setStroke(dp(1), th.line);
                card.setBackground(c);
                card.setElevation(dp(th.cardElev));
                card.setPadding(dp(12), dp(12), dp(14), dp(12));
                clp.bottomMargin = dp(10);
                break;
        }
        card.setLayoutParams(clp);
        ripple(card, th.rCard);

        card.setTag(R.id.tag_kind, Integer.valueOf(SLOT_ROW));
        card.setTag(R.id.tag_holder, h);
        card.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                RowHolder rh = (RowHolder) v.getTag(R.id.tag_holder);
                if (rh.rec == null) return;
                if (selMode) toggleSel(rh.rec, rh); else showDetail(rh.rec);
            }
        });
        h.thumb.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                RowHolder rh = (RowHolder) ((View) v.getParent()).getTag(R.id.tag_holder);
                if (rh.rec != null && rh.rec.img != null) showImage(rh.rec.img);
            }
        });
        card.setOnLongClickListener(new View.OnLongClickListener() {
            public boolean onLongClick(View v) {
                RowHolder rh = (RowHolder) v.getTag(R.id.tag_holder);
                if (rh.rec == null) return true;
                if (selMode) {
                    toggleSel(rh.rec, rh);
                } else {
                    showActionSheet(rh.rec);
                }
                return true;
            }
        });
        return card;
    }

    /** 图标形态：实心块 / 方角描边 / 圆球 / 圆环 / 内凹圆槽 */
    private void styleIcon(TextView icon, int bg, int fg) {
        switch (th.iconStyle) {
            case Theme.ICON_OUTLINE: {
                GradientDrawable g = new GradientDrawable();
                g.setShape(GradientDrawable.RECTANGLE);
                g.setColor(0x00000000);
                g.setStroke(dp(1), fg);
                g.setCornerRadius(dp(2));
                icon.setBackground(g);
                icon.setTextColor(fg);
                break;
            }
            case Theme.ICON_RING: {
                GradientDrawable g = new GradientDrawable();
                g.setShape(GradientDrawable.OVAL);
                g.setColor(0x00000000);
                g.setStroke(dp(1), fg);
                icon.setBackground(g);
                icon.setTextColor(fg);
                break;
            }
            case Theme.ICON_INSET:
                icon.setBackground(Drawables.insetCircle(th.surface,
                        Drawables.withAlpha(th.muted, 110), 0xF2FFFFFF));
                break;
            case Theme.ICON_CIRCLE: {
                GradientDrawable g = rounded(bg, 999);
                icon.setBackground(g);
                icon.setElevation(dp(3));
                icon.setTextColor(fg);
                break;
            }
            default: {
                if (th.rowStyle == Theme.ROW_HARD) {
                    icon.setBackground(Drawables.hard(bg, th.ink, dp(th.rChip), dp(2),
                            dp(2), dp(2), Drawables.withAlpha(th.ink, 60)));
                } else {
                    icon.setBackground(rounded(bg, th.rChip + 1));
                }
                icon.setTextColor(fg);
                break;
            }
        }
    }

    private void bindRow(View card, Slot s) {
        RowHolder h = (RowHolder) card.getTag(R.id.tag_holder);
        Rec r = s.rec;
        h.rec = r;
        boolean income = r.type == T_INCOME;

        h.icon.setText(iconOf(r));
        styleIcon(h.icon, bgOf(r), fgOf(r));
        if (h.pick != null) paintPick(h.pick, sel.contains(r));
        if (h.no != null) h.no.setText(String.format(Locale.US, "%02d", rowSeq++));
        h.name.setText(catOf(r));

        if (r.note != null && r.note.length() > 0) {
            h.note.setText(r.note);
            h.note.setVisibility(View.VISIBLE);
        } else {
            h.note.setVisibility(View.GONE);
        }

        if (r.img != null && r.img.length() > 0 && imageFile(r.img).exists()) {
            Bitmap b = thumb(r.img);
            h.thumb.setImageBitmap(b);
            h.thumb.setVisibility(b != null ? View.VISIBLE : View.GONE);
        } else {
            h.thumb.setImageDrawable(null);
            h.thumb.setVisibility(View.GONE);
        }

        h.amount.setText(income
                ? getString(R.string.plus_amount_fmt, money(r.amount))
                : getString(R.string.minus_amount_fmt, money(r.amount)));
        h.amount.setTextColor(income ? th.income : th.ink);
        if (th.glow) {
            h.amount.setShadowLayer(6f, 0, 0,
                    Drawables.withAlpha(income ? th.income : th.primary, 90));
        }

        Calendar c = s.cal;
        h.time.setText(getString(R.string.time_fmt,
                c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE)));
    }

    private View newHeadView() {
        HeadHolder h = new HeadHolder();
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.HORIZONTAL);
        box.setGravity(Gravity.BOTTOM);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        blp.setMargins(dp(2), dp(16), dp(4), dp(10));
        box.setLayoutParams(blp);

        if (headerBarBg == null) headerBarBg = rounded(th.primary, 2);
        h.bar = new View(this);
        h.bar.setBackground(headerBarBg);
        LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(dp(3), dp(16));
        bl.rightMargin = dp(8);
        bl.bottomMargin = dp(3);
        box.addView(h.bar, bl);

        h.day = new TextView(this);
        h.day.setTextSize(14);
        h.day.setTextColor(th.ink);
        h.day.setTypeface(bold());
        box.addView(h.day, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        LinearLayout right = new LinearLayout(this);
        right.setOrientation(LinearLayout.VERTICAL);
        right.setGravity(Gravity.END);

        h.sum = new TextView(this);
        h.sum.setTextSize(21);
        h.sum.setTypeface(bold());
        h.sum.setGravity(Gravity.END);
        right.addView(h.sum);

        h.cnt = new TextView(this);
        h.cnt.setTextSize(11);
        h.cnt.setTextColor(th.muted);
        h.cnt.setGravity(Gravity.END);
        right.addView(h.cnt);

        box.addView(right);
        box.setTag(R.id.tag_kind, Integer.valueOf(SLOT_HEAD));
        box.setTag(R.id.tag_holder, h);
        return box;
    }

    private void bindHead(View box, Slot s) {
        HeadHolder h = (HeadHolder) box.getTag(R.id.tag_holder);
        Calendar now = Calendar.getInstance();
        Calendar c = s.cal;
        Calendar y = Calendar.getInstance();
        y.add(Calendar.DAY_OF_YEAR, -1);
        if (sameDay(c, now)) {
            h.day.setText(R.string.today);
        } else if (sameDay(c, y)) {
            h.day.setText(R.string.yesterday);
        } else {
            h.day.setText(getString(R.string.day_fmt,
                    c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH)));
        }
        if (s.exp == 0 && s.inc > 0) {
            h.sum.setText(getString(R.string.plus_amount_fmt, money(s.inc)));
            h.sum.setTextColor(th.income);
        } else {
            h.sum.setText(getString(R.string.minus_amount_fmt, money(s.exp)));
            h.sum.setTextColor(th.primary);
        }
        h.cnt.setText(s.inc > 0
                ? getString(R.string.day_count_income_fmt, s.count, money(s.inc))
                : getString(R.string.day_count_fmt, s.count));
    }

    private View emptyView() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        blp.topMargin = dp(56);
        box.setLayoutParams(blp);

        TextView icon = new TextView(this);
        icon.setText("¥");
        icon.setTextSize(27);
        icon.setTypeface(bold());
        icon.setTextColor(th.onPrimary);
        icon.setGravity(Gravity.CENTER);
        GradientDrawable badge = th.heroGradient
                ? new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{th.heroTop, th.heroBottom})
                : rounded(th.heroTop, 40);
        badge.setCornerRadius(dp(40));
        icon.setBackground(badge);
        icon.setElevation(dp(th.flat ? 0 : 3));
        box.addView(icon, new LinearLayout.LayoutParams(dp(68), dp(68)));

        int str = R.string.empty_hint;
        if (query.length() > 0) str = R.string.empty_search;
        else if (filterYear >= 0) str = R.string.empty_day;

        TextView t = new TextView(this);
        t.setText(str);
        t.setTextSize(14);
        t.setTextColor(th.muted);
        t.setGravity(Gravity.CENTER);
        t.setLineSpacing(dp(5), 1f);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(16);
        box.addView(t, lp);

        TextView cta = pillBtn(getString(R.string.empty_cta), true);
        LinearLayout.LayoutParams clp2 = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        clp2.topMargin = dp(18);
        cta.setLayoutParams(clp2);
        cta.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { showAddDialog(null); }
        });
        box.addView(cta);
        return box;
    }

    // ================= 主题切换 =================

    /** 主题弹层：七套主题卡片（色块 + 名称 + 说明 + 圆形勾选，当前项高亮） */
    private void showThemePicker() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        Theme[] all = Theme.all();
        for (int i = 0; i < all.length; i++) {
            final Theme t = all[i];
            boolean on = t.id.equals(th.id);
            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.HORIZONTAL);
            card.setGravity(Gravity.CENTER_VERTICAL);
            card.setPadding(dp(11), dp(10), dp(11), dp(10));
            GradientDrawable bg = rounded(th.surface, 16);
            bg.setStroke(dp(on ? 2 : 1), on ? th.primary : th.line);
            card.setBackground(bg);
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            cp.bottomMargin = dp(9);
            card.setLayoutParams(cp);

            LinearLayout sw = new LinearLayout(this);
            sw.setOrientation(LinearLayout.HORIZONTAL);
            int[] colors = t.swatch();
            for (int k = 0; k < colors.length; k++) {
                View chip = new View(this);
                chip.setBackground(rounded(colors[k], 6));
                LinearLayout.LayoutParams chp = new LinearLayout.LayoutParams(dp(13), dp(26));
                if (k > 0) chp.leftMargin = dp(3);
                sw.addView(chip, chp);
            }
            card.addView(sw);

            LinearLayout mid = new LinearLayout(this);
            mid.setOrientation(LinearLayout.VERTICAL);
            LinearLayout.LayoutParams mp = new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            mp.leftMargin = dp(11);
            mid.addView(tv(t.name, 13.5f, th.ink, true));
            mid.addView(tv(t.desc, 10.5f, th.muted, false));
            card.addView(mid, mp);

            TextView ck = tv(on ? "✓" : "", 12, t.onPrimary, true);
            ck.setGravity(Gravity.CENTER);
            GradientDrawable ckb = new GradientDrawable();
            ckb.setShape(GradientDrawable.OVAL);
            if (on) {
                ckb.setColor(t.primary);
                ckb.setStroke(dp(2), t.primary);
            } else {
                ckb.setColor(0x00000000);
                ckb.setStroke(dp(2), th.line);
            }
            ck.setBackground(ckb);
            card.addView(ck, new LinearLayout.LayoutParams(dp(22), dp(22)));

            card.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    if (sheetDlg != null) sheetDlg.dismiss();
                    if (!t.id.equals(th.id)) {
                        Theme.set(MainActivity.this, t.id);
                        recreate();
                    }
                }
            });
            ripple(card, 16);
            c.addView(card);
        }
        c.addView(tv(getString(R.string.theme_note), 11, th.muted, false));

        c.addView(groupBox(getString(R.string.backup), new View[]{
                sheetRow("\uD83D\uDCE5", th.field, th.ink, getString(R.string.auto_bk_row),
                        autoBkSub(), new View.OnClickListener() {
                            public void onClick(View v) { toggleAutoBk(); }
                        }),
                sheetRow("\uD83D\uDCBE", th.field, th.ink, getString(R.string.auto_bk_now),
                        getString(R.string.auto_bk_now_desc), new View.OnClickListener() {
                            public void onClick(View v) { backupNow(); }
                        })
        }));

        TextView beta = tv(getString(R.string.about_beta), 10.5f, th.muted, false);
        beta.setPadding(dp(4), dp(6), dp(4), 0);
        c.addView(beta);

        String zip = p().getString("last_crash", "");
        if (zip != null && zip.length() > 0 && new File(zip).exists()) {
            c.addView(groupBox(null, new View[]{
                    sheetRow("\uD83E\uDE79", th.field, th.ink, getString(R.string.crash_backup_row),
                            new File(zip).getName(),
                            new View.OnClickListener() {
                                public void onClick(View v) {
                                    final List<Rec> snap = new ArrayList<Rec>(recs);
                                    IO.execute(new Runnable() {
                                        public void run() {
                                            final String name = exportZipSnap(snap, "小账记-崩溃备份-"
                                                    + new SimpleDateFormat("yyyyMMdd-HHmm", Locale.CHINA)
                                                    .format(new Date()) + ".zip");
                                            runOnUiThread(new Runnable() {
                                                public void run() {
                                                    Toast.makeText(MainActivity.this,
                                                            name == null ? getString(R.string.backup_failed)
                                                                    : getString(R.string.backup_saved_downloads, name),
                                                            Toast.LENGTH_LONG).show();
                                                }
                                            });
                                        }
                                    });
                                }
                            })
            }));
        }

        TextView done = pillBtn(getString(R.string.done), true);
        done.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { if (sheetDlg != null) sheetDlg.dismiss(); }
        });
        LinearLayout foot = new LinearLayout(this);
        foot.setGravity(Gravity.END);
        foot.addView(done);
        sheet(getString(R.string.sheet_theme), c, foot, false).show();
    }

    // ================= 弹层基础设施（按 Mobbin 惯例：底部弹层 / 居中确认 / 轻提示）=================

    private TextView tv(String text, float size, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(size);
        t.setTextColor(color);
        if (bold) t.setTypeface(bold());
        return t;
    }

    private TextView pillBtn(String label, boolean solid) {
        TextView t = tv(label, 13.5f, solid ? th.onPrimary : th.muted, true);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(22), dp(12), dp(22), dp(12));
        t.setBackground(rounded(solid ? th.primary : th.field, 999));
        ripple(t, 999);
        return t;
    }

    private View groupBox(String label, View[] rows) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bp.bottomMargin = dp(12);
        box.setLayoutParams(bp);
        if (label != null) {
            TextView l = tv(label, 11.5f, th.muted, true);
            l.setPadding(dp(4), dp(10), dp(4), dp(6));
            box.addView(l);
        }
        LinearLayout inner = new LinearLayout(this);
        inner.setOrientation(LinearLayout.VERTICAL);
        inner.setBackground(rounded(th.surface2, th.rCard + 2));
        inner.setClipToOutline(true);
        for (int i = 0; i < rows.length; i++) {
            if (i > 0) {
                View div = new View(this);
                div.setBackgroundColor(th.line);
                LinearLayout.LayoutParams dp1 = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, dp(1));
                dp1.leftMargin = dp(14);
                inner.addView(div, dp1);
            }
            inner.addView(rows[i]);
        }
        box.addView(inner);
        return box;
    }

    /** 分组列表行：图标块 + 标题 + 副标题 + 箭头 */
    private View sheetRow(String icon, int iconBg, int iconFg, String title, String sub,
                          View.OnClickListener click) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(14), dp(13), dp(14), dp(13));
        row.setBackground(rounded(th.surface, 0));
        if (icon != null) {
            TextView ic = tv(icon, 16, iconFg, false);
            ic.setGravity(Gravity.CENTER);
            styleIcon(ic, iconBg, iconFg);
            LinearLayout.LayoutParams ip = new LinearLayout.LayoutParams(dp(34), dp(34));
            ip.rightMargin = dp(11);
            row.addView(ic, ip);
        }
        LinearLayout mid = new LinearLayout(this);
        mid.setOrientation(LinearLayout.VERTICAL);
        mid.addView(tv(title, 13.5f, th.ink, true));
        if (sub != null && sub.length() > 0) {
            TextView s = tv(sub, 11, th.muted, false);
            s.setPadding(0, dp(2), 0, 0);
            mid.addView(s);
        }
        row.addView(mid, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        if (click != null) {
            row.addView(tv("›", 15, th.muted, false));
            row.setOnClickListener(click);
            ripple(row, th.rCard);
        }
        return row;
    }

    /** 操作行（长按菜单 / 行动菜单） */
    private View actRow(String icon, String label, int color, View.OnClickListener click) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(15), dp(14), dp(15), dp(14));
        row.setBackground(rounded(th.surface2, 16));
        LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rp.bottomMargin = dp(8);
        row.setLayoutParams(rp);
        if (icon != null) {
            TextView ic = tv(icon, 16, color, false);
            ic.setPadding(0, 0, dp(10), 0);
            row.addView(ic);
        }
        row.addView(tv(label, 13.5f, color, true), new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        if (click != null) {
            row.setOnClickListener(click);
            ripple(row, 16);
        }
        return row;
    }

    /** 高度封顶的 ScrollView：防止弹层比屏幕还高，把标题栏/✕/底部按钮挤出屏幕（关不掉） */
    static class CappedScroll extends ScrollView {
        private final int maxH;
        CappedScroll(Context c, int maxH) {
            super(c);
            this.maxH = maxH;
        }
        @Override
        protected void onMeasure(int wSpec, int hSpec) {
            super.onMeasure(wSpec, View.MeasureSpec.makeMeasureSpec(maxH, View.MeasureSpec.AT_MOST));
        }
    }

    /** 统一底部弹层：拖拽条 + 标题 + 关闭 + 内容 + 底部操作条 */
    private Dialog sheet(String title, View content, View footer, boolean verticalFoot) {
        final Dialog d = new Dialog(this);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        d.setCanceledOnTouchOutside(true);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);

        if (th.rowStyle == Theme.ROW_HARD) {
            box.setBackground(Drawables.hard(th.surface, th.ink, 0, dp(2), -dp(3), -dp(3), 0));
        } else {
            GradientDrawable bg = new GradientDrawable();
            bg.setColor(th.surface);
            float r = th.squareSheet ? 0 : dp(th.rCard + 10);
            bg.setCornerRadii(new float[]{r, r, r, r, 0, 0, 0, 0});
            if (!th.id.equals("depth")) bg.setStroke(dp(1), th.line);
            box.setBackground(bg);
        }

        if (!th.squareSheet) {
            View grab = new View(this);
            grab.setBackground(rounded(Drawables.withAlpha(th.muted, 110), 99));
            LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(dp(38), dp(4));
            glp.topMargin = dp(9);
            glp.gravity = Gravity.CENTER_HORIZONTAL;
            box.addView(grab, glp);
        }

        LinearLayout sh = new LinearLayout(this);
        sh.setOrientation(LinearLayout.HORIZONTAL);
        sh.setGravity(Gravity.CENTER_VERTICAL);
        sh.setPadding(dp(16), dp(11), dp(16), 0);
        TextView t = tv(title, 16, th.ink, true);
        sh.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        final TextView x = tv("✕", 13, th.muted, true);
        x.setGravity(Gravity.CENTER);
        x.setBackground(rounded(th.field, 999));
        x.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { d.dismiss(); }
        });
        sh.addView(x, new LinearLayout.LayoutParams(dp(30), dp(30)));
        box.addView(sh);

        // 内容滚动区：高度最多占屏 62%，保证标题栏（✕）和底部按钮永远在屏幕内
        int cap = (int) (getResources().getDisplayMetrics().heightPixels * 0.62f);
        ScrollView sv = new CappedScroll(this, cap);
        sv.setPadding(dp(16), dp(12), dp(16), dp(6));
        sv.setVerticalScrollBarEnabled(false);
        sv.addView(content);
        box.addView(sv, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        if (footer != null) {
            LinearLayout ft = new LinearLayout(this);
            ft.setOrientation(verticalFoot ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
            ft.setGravity(Gravity.CENTER_VERTICAL);
            ft.setPadding(dp(16), dp(10), dp(16), dp(14));
            View rule = new View(this);
            rule.setBackgroundColor(th.line);
            LinearLayout ftWrap = new LinearLayout(this);
            ftWrap.setOrientation(LinearLayout.VERTICAL);
            ftWrap.addView(rule, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(1)));
            ft.addView(footer, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            ftWrap.addView(ft);
            box.addView(ftWrap);
        }

        d.setContentView(box);
        Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(0x00000000));
            w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            w.setGravity(Gravity.BOTTOM);
            w.setDimAmount(0.46f);
            w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        }
        sheetDlg = d;
        return d;
    }

    private Dialog sheet(String title, View content) {
        return sheet(title, content, null, false);
    }

    /** 居中确认弹窗：图标 + 标题 + 说明 + 按钮竖排（破坏性动作用红色） */
    private Dialog alert(String icon, String title, String msg, String danger, String cancel,
                         final View.OnClickListener onDanger) {
        if (dead()) return null;              // 异步回调里可能 Activity 已销毁
        final Dialog d = new Dialog(this);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(th.surface);
        bg.setCornerRadius(dp(th.squareSheet ? 0 : 22));
        bg.setStroke(dp(1), th.line);
        box.setBackground(bg);
        box.setGravity(Gravity.CENTER_HORIZONTAL);

        TextView ic = tv(icon, 25, th.negative, false);
        ic.setGravity(Gravity.CENTER);
        ic.setBackground(rounded(th.primarySoft, th.squareSheet ? 6 : 19));
        LinearLayout.LayoutParams ip = new LinearLayout.LayoutParams(dp(54), dp(54));
        ip.topMargin = dp(20);
        box.addView(ic, ip);

        TextView h = tv(title, 16, th.ink, true);
        h.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams hp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hp.topMargin = dp(12);
        hp.leftMargin = dp(20);
        hp.rightMargin = dp(20);
        box.addView(h, hp);

        TextView p = tv(msg, 12.5f, th.muted, false);
        p.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams pp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        pp.topMargin = dp(8);
        pp.leftMargin = dp(22);
        pp.rightMargin = dp(22);
        pp.bottomMargin = dp(18);
        box.addView(p, pp);

        View ruleTop = new View(this);
        ruleTop.setBackgroundColor(th.line);
        box.addView(ruleTop, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(1)));

        TextView del = tv(danger, 14.5f, th.negative, true);
        del.setGravity(Gravity.CENTER);
        del.setPadding(0, dp(15), 0, dp(15));
        del.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { d.dismiss(); if (onDanger != null) onDanger.onClick(v); }
        });
        box.addView(del, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        View rule = new View(this);
        rule.setBackgroundColor(th.line);
        box.addView(rule, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(1)));

        TextView can = tv(cancel, 14.5f, th.primary, true);
        can.setGravity(Gravity.CENTER);
        can.setPadding(0, dp(15), 0, dp(15));
        can.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { d.dismiss(); }
        });
        box.addView(can, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        d.setContentView(box);
        Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(0x00000000));
            int m = dp(26);
            w.setLayout(getResources().getDisplayMetrics().widthPixels - m * 2,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            w.setGravity(Gravity.CENTER);
            w.setDimAmount(0.5f);
            w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        }
        return d;
    }

    /** 底部轻提示 + 撤销（Mobbin 里最常见的可回退反馈） */
    private final java.util.ArrayList<View> undoBars = new java.util.ArrayList<View>();

    private void toastUndo(String msg, final Runnable undo) {
        ViewGroup root = (ViewGroup) findViewById(android.R.id.content);
        final LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setBackground(rounded(th.ink, 999));
        bar.setElevation(dp(12));
        bar.setPadding(dp(18), dp(12), dp(18), dp(12));
        bar.addView(tv(msg, 12.5f, th.surface, true), new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        TextView u = tv(getString(R.string.undo), 12.5f, th.primary, true);
        u.setContentDescription(getString(R.string.undo));
        u.setPadding(dp(16), 0, 0, 0);
        u.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                if (undo != null) undo.run();
                if (bar.getParent() != null) ((ViewGroup) bar.getParent()).removeView(bar);
            }
        });
        bar.addView(u);
        FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        p.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
        p.bottomMargin = dp(150);
        root.addView(bar, p);
        bar.postDelayed(new Runnable() {
            public void run() {
                if (dead()) return;              // Activity 已销毁就别再动这棵视图树（审查 3-L3）
                if (bar.getParent() != null) ((ViewGroup) bar.getParent()).removeView(bar);
            }
        }, 6500);
        undoBars.add(bar);
    }

    private String noteOf(Rec r) {
        return (r.note == null || r.note.length() == 0) ? catOf(r) : r.note;
    }

    /** 长按一条记录 → 行动菜单 */
    private void showActionSheet(final Rec r) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.addView(sheetRow(iconOf(r), bgOf(r), fgOf(r),
                (r.type == T_INCOME ? "+" : "-") + money(r.amount) + " · " + catOf(r),
                noteOf(r), null));
        View.OnClickListener edit = new View.OnClickListener() {
            public void onClick(View v) {
                if (sheetDlg != null) sheetDlg.dismiss();
                showAddDialog(r);
            }
        };
        c.addView(actRow("✏\uFE0F", getString(R.string.act_edit), th.ink, edit));
        c.addView(actRow("\uD83D\uDCC4", getString(R.string.act_copy), th.ink,
                new View.OnClickListener() {
                    public void onClick(View v) {
                        if (sheetDlg != null) sheetDlg.dismiss();
                        Rec copy = cloneRec(r);
                        copy.ts = System.currentTimeMillis();
                        recs.add(copy);
                        needSort = true;
                        saveAsync();
                        refresh();
                        toastUndo(getString(R.string.saved_toast) + " · " + catOf(copy), null);
                    }
                }));
        c.addView(actRow("\uD83D\uDDD1", getString(R.string.act_delete), th.negative,
                new View.OnClickListener() {
                    public void onClick(View v) {
                        if (sheetDlg != null) sheetDlg.dismiss();
                        confirmDelete(r);
                    }
                }));
        c.addView(actRow(null, getString(R.string.cancel), th.muted,
                new View.OnClickListener() {
                    public void onClick(View v) { if (sheetDlg != null) sheetDlg.dismiss(); }
                }));
        sheet("", c).show();
    }

    private Rec cloneRec(Rec r) {
        Rec n = new Rec();
        n.amount = r.amount;
        n.type = r.type;
        n.cat = r.cat;
        n.note = r.note;
        n.ts = r.ts;
        n.img = r.img;
        return n;
    }

    private void showThemePickerLegacy() {
        final AlertDialog[] ref = new AlertDialog[1];
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(18), dp(4), dp(18), dp(2));

        Theme[] all = Theme.all();
        for (final Theme t : all) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(12), dp(12), dp(12), dp(12));
            GradientDrawable rbg = rounded(t.surface, 14);
            rbg.setStroke(dp(1), t.line);
            row.setBackground(rbg);
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rlp.topMargin = dp(10);
            row.setLayoutParams(rlp);

            // 色块预览
            LinearLayout sw = new LinearLayout(this);
            sw.setOrientation(LinearLayout.HORIZONTAL);
            int[] colors = t.swatch();
            for (int col : colors) {
                View dot = new View(this);
                GradientDrawable dg = rounded(col, 6);
                dg.setStroke(dp(1), t.line);
                dot.setBackground(dg);
                LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(dp(16), dp(28));
                dlp.rightMargin = dp(3);
                sw.addView(dot, dlp);
            }
            row.addView(sw);

            LinearLayout txt = new LinearLayout(this);
            txt.setOrientation(LinearLayout.VERTICAL);
            LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            tlp.leftMargin = dp(12);
            row.addView(txt, tlp);

            TextView name = new TextView(this);
            name.setText(t.name);
            name.setTextSize(15);
            name.setTypeface(bold());
            name.setTextColor(t.ink);
            txt.addView(name);

            TextView desc = new TextView(this);
            desc.setText(t.desc);
            desc.setTextSize(11);
            desc.setTextColor(t.muted);
            txt.addView(desc);

            TextView mark = new TextView(this);
            mark.setText(t.id.equals(th.id) ? "✓" : "");
            mark.setTextSize(18);
            mark.setTypeface(bold());
            mark.setTextColor(t.primary);
            mark.setGravity(Gravity.CENTER);
            row.addView(mark, new LinearLayout.LayoutParams(dp(28),
                    ViewGroup.LayoutParams.WRAP_CONTENT));

            row.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    if (t.id.equals(th.id)) {
                        Toast.makeText(MainActivity.this, R.string.theme_same, Toast.LENGTH_SHORT).show();
                        return;
                    }
                    // 必须先关掉弹窗再 recreate()：弹窗挂在 Activity 的 window token 上，
                    // 否则会在旧实例上重建、弹窗残留（审查 P1-6）
                    if (ref[0] != null) ref[0].dismiss();
                    if (isFinishing() || (Build.VERSION.SDK_INT >= 17 && isDestroyed())) return;
                    Theme.set(MainActivity.this, t.id);
                    recreate();
                }
            });
            box.addView(row);
        }

        ScrollView sc = new ScrollView(dlgCtx());
        LinearLayout wrap = new LinearLayout(dlgCtx());
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.addView(box);
        sc.addView(wrap);
        AlertDialog d = new AlertDialog.Builder(dlgCtx())
                .setTitle(R.string.theme_title)
                .setView(sc)
                .setNegativeButton(R.string.got_it, null)
                .create();
        ref[0] = d;
        d.show();
    }

    // ================= 月份 / 筛选 =================

    private void shiftMonth(int delta) {
        Calendar c = Calendar.getInstance();
        c.set(selYear, selMonth, 1);
        c.add(Calendar.MONTH, delta);
        if (c.after(Calendar.getInstance())) return;
        selYear = c.get(Calendar.YEAR);
        selMonth = c.get(Calendar.MONTH);
        filterYear = -1;
        filterDayOfYear = -1;
        saveViewMonth();
        refresh();
    }

    /** 当前账本里「有记录的月份」集合（year*12+month），月份箭头据此决定跳去哪 / 是否置灰 */
    private java.util.TreeSet<Integer> monthsWithRecords() {
        java.util.TreeSet<Integer> set = new java.util.TreeSet<Integer>();
        String bk = curBookId();
        for (Rec r : recs) {
            if (!bk.equals(r.book)) continue;
            Calendar c = of(r.ts);
            set.add(c.get(Calendar.YEAR) * 12 + c.get(Calendar.MONTH));
        }
        return set;
    }

    /** 跳到指定月份（-1 = 没有可跳的月份，按钮本来就是灰的） */
    private void jumpToMonth(int ym) {
        if (ym < 0) return;
        int y = ym / 12, m = ym % 12;
        if (y == selYear && m == selMonth) return;
        selYear = y;
        selMonth = m;
        filterYear = -1;
        filterDayOfYear = -1;
        saveViewMonth();
        refresh();
    }

    private void backToThisMonth() {
        Calendar now = Calendar.getInstance();
        selYear = now.get(Calendar.YEAR);
        selMonth = now.get(Calendar.MONTH);
        saveViewMonth();
        refresh();
    }

    private void saveViewMonth() {
        getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putInt(VIEW_YM, selYear * 100 + selMonth).apply();
    }

    private void showDatePicker() {
        Calendar c = Calendar.getInstance();
        c.set(selYear, selMonth, 1);
        int maxDay = c.getActualMaximum(Calendar.DAY_OF_MONTH);
        int day = Math.min(Calendar.getInstance().get(Calendar.DAY_OF_MONTH), maxDay);
        DatePickerDialog dp = new DatePickerDialog(dlgCtx(), new DatePickerDialog.OnDateSetListener() {
            public void onDateSet(DatePicker view, int year, int month, int dayOfMonth) {
                Calendar t = Calendar.getInstance();
                t.set(Calendar.YEAR, year);
                t.set(Calendar.MONTH, month);
                t.set(Calendar.DAY_OF_MONTH, dayOfMonth);
                selYear = year;
                selMonth = month;
                filterYear = year;
                filterDayOfYear = t.get(Calendar.DAY_OF_YEAR);
                saveViewMonth();
                refresh();
            }
        }, selYear, selMonth, day);
        // 不许选未来：否则会跳到未来月份并写进 VIEW_YM，recreate() 后又被守卫拒绝（审查 P1-8）
        dp.getDatePicker().setMaxDate(System.currentTimeMillis());
        dp.show();
    }

    private void showSearch() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);

        c.addView(tv(getString(R.string.search_name_label), 11.5f, th.muted, true));
        final EditText name = new EditText(this);
        name.setHint(R.string.search_hint_name);
        name.setTextSize(15);
        name.setTextColor(th.ink);
        name.setHintTextColor(th.muted);
        name.setSingleLine(true);
        name.setText(query);
        name.setBackground(rounded(th.field, th.rField));
        name.setPadding(dp(14), dp(12), dp(14), dp(12));
        LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        nlp.topMargin = dp(6);
        c.addView(name, nlp);

        TextView al = tv(getString(R.string.search_amount_label), 11.5f, th.muted, true);
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        alp.topMargin = dp(14);
        c.addView(al, alp);

        final EditText amt = new EditText(this);
        amt.setHint(R.string.search_hint_amount);
        amt.setTextSize(15);
        amt.setTextColor(th.ink);
        amt.setHintTextColor(th.muted);
        amt.setSingleLine(true);
        amt.setInputType(InputType.TYPE_CLASS_TEXT);
        amt.setText(amountExpr());
        amt.setBackground(rounded(th.field, th.rField));
        amt.setPadding(dp(14), dp(12), dp(14), dp(12));
        LinearLayout.LayoutParams alp2 = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        alp2.topMargin = dp(6);
        c.addView(amt, alp2);

        TextView help = tv(getString(R.string.search_amount_help), 10.5f, th.muted, false);
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hlp.topMargin = dp(6);
        c.addView(help, hlp);

        LinearLayout foot = new LinearLayout(this);
        foot.setGravity(Gravity.END);
        TextView clr = pillBtn(getString(R.string.search_clear), false);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        clp.rightMargin = dp(10);
        clr.setLayoutParams(clp);
        clr.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                query = "";
                qMin = -1;
                qMax = -1;
                if (sheetDlg != null) sheetDlg.dismiss();
                refresh();
            }
        });
        TextView go = pillBtn(getString(R.string.search), true);
        go.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                query = name.getText().toString().trim();
                parseAmountExpr(amt.getText().toString());
                if (sheetDlg != null) sheetDlg.dismiss();
                refresh();
            }
        });
        foot.addView(clr);
        foot.addView(go);

        Dialog d = sheet(getString(R.string.search), c, foot, false);
        Window w = d.getWindow();
        if (w != null) {
            w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
                    | WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE);
        }
        d.show();
        name.requestFocus();
        name.setSelection(name.getText().length());
    }

    private String amountExpr() {
        if (qMin >= 0 && qMax >= 0) {
            if (Math.abs(qMin - qMax) < 0.001) return "=" + money(qMin);
            return money(qMin) + "-" + money(qMax);
        }
        if (qMin >= 0) return ">=" + money(qMin);
        if (qMax >= 0) return "<=" + money(qMax);
        return "";
    }

    /** 金额表达式：>50 / >=50 / <50 / <=50 / =29.98 / 10-50 / 29.98 */
    private void parseAmountExpr(String s) {
        qMin = -1;
        qMax = -1;
        if (s == null) return;
        String t = s.trim().replace(" ", "").replace("¥", "").replace("￥", "");
        if (t.length() == 0) return;
        try {
            if (t.startsWith(">=")) { qMin = Double.parseDouble(t.substring(2)); return; }
            if (t.startsWith(">")) { qMin = Double.parseDouble(t.substring(1)) + 0.005; return; }
            if (t.startsWith("<=")) { qMax = Double.parseDouble(t.substring(2)); return; }
            if (t.startsWith("<")) { qMax = Double.parseDouble(t.substring(1)) - 0.005; return; }
            if (t.startsWith("=")) { qMin = qMax = Double.parseDouble(t.substring(1)); return; }
            int dash = t.indexOf('-');
            if (dash > 0) {
                qMin = Double.parseDouble(t.substring(0, dash));
                qMax = Double.parseDouble(t.substring(dash + 1));
                if (qMin > qMax) { double x = qMin; qMin = qMax; qMax = x; }
                return;
            }
            qMin = qMax = Double.parseDouble(t);
        } catch (Exception ignored) {
            qMin = -1;
            qMax = -1;
        }
    }

    // ================= 分类统计 =================

    private void showStats() {
        double[] exp = new double[catsExp.length];
        double[] inc = new double[catsIn.length];
        double tExp = 0, tInc = 0;
        final String sbk = curBookId();                 // 统计只算当前账本
        for (Rec r : recs) {
            if (!sbk.equals(r.book)) continue;
            if (!inSelectedMonth(r)) continue;
            if (r.type == T_INCOME) {
                inc[Math.min(Math.max(r.cat, 0), inc.length - 1)] += r.amount;
                tInc += r.amount;
            } else {
                exp[Math.min(Math.max(r.cat, 0), exp.length - 1)] += r.amount;
                tExp += r.amount;
            }
        }
        if (tExp == 0 && tInc == 0) {
            Toast.makeText(this, R.string.stats_empty, Toast.LENGTH_SHORT).show();
            return;
        }

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(6), dp(20), dp(4));

        TextView title = new TextView(this);
        title.setText(getString(R.string.month_fmt, selYear, selMonth + 1)
                + " · " + curBook().name);
        title.setTextSize(13);
        title.setTextColor(th.muted);
        box.addView(title);

        if (tExp > 0) {
            statsSection(box, getString(R.string.type_expense), exp, catsExp, iconsExp,
                    th.catFg, th.primary, tExp);
        }
        if (tInc > 0) {
            statsSection(box, getString(R.string.type_income), inc, catsIn, iconsIn,
                    null, th.income, tInc);
        }

        box.setPadding(dp(20), dp(6), dp(20), dp(4));
        ScrollView sc = new ScrollView(dlgCtx());
        sc.addView(box);
        dialog().setTitle(R.string.stats_title).setView(sc)
                .setPositiveButton(R.string.close_btn, null).show();
    }

    private void statsSection(LinearLayout box, String title, double[] vals, String[] names,
                              String[] icons, int[] fgs, int titleColor, double total) {
        TextView h = new TextView(this);
        h.setText(getString(R.string.pill_fmt, title, money(total)));
        h.setTextSize(15);
        h.setTypeface(bold());
        h.setTextColor(titleColor);
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hlp.topMargin = dp(16);
        box.addView(h, hlp);

        List<Integer> order = new ArrayList<>();
        for (int i = 0; i < vals.length; i++) if (vals[i] > 0) order.add(i);
        Collections.sort(order, new Comparator<Integer>() {
            public int compare(Integer a, Integer b) { return Double.compare(vals[b], vals[a]); }
        });

        for (int idx : order) {
            final int i = idx;
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rlp.topMargin = dp(12);
            row.setLayoutParams(rlp);

            TextView n = new TextView(this);
            n.setText(icons[i] + " " + names[i]);
            n.setTextSize(14);
            n.setTextColor(th.ink);
            row.addView(n, new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            int pct = (int) Math.round(vals[i] / total * 100);
            TextView a = new TextView(this);
            a.setText(getString(R.string.amount_fmt, money(vals[i])));
            a.setTextSize(14);
            a.setTypeface(bold());
            a.setTextColor(th.ink);
            row.addView(a);

            TextView p = new TextView(this);
            p.setText(getString(R.string.percent_fmt, pct));
            p.setTextSize(11);
            p.setTextColor(th.muted);
            p.setGravity(Gravity.END);
            p.setWidth(dp(42));
            row.addView(p);
            box.addView(row);

            LinearLayout bar = new LinearLayout(this);
            bar.setOrientation(LinearLayout.HORIZONTAL);
            bar.setBackground(rounded(th.field, 4));
            View fill = new View(this);
            fill.setBackground(rounded(fgs == null ? th.income : fgs[i], 4));
            bar.addView(fill, new LinearLayout.LayoutParams(0, dp(8),
                    Math.max(0.02f, (float) (vals[i] / total))));
            bar.addView(new View(this), new LinearLayout.LayoutParams(0, dp(8),
                    Math.max(0.02f, (float) (1 - vals[i] / total))));
            LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(8));
            blp.topMargin = dp(8);
            box.addView(bar, blp);
        }
    }

    // ================= 预算 =================

    private String budgetKey() {
        return "budget_" + curBookId() + "_" + selYear + "_" + (selMonth + 1);   // 每个账本各算各的
    }

    private double getBudget() {
        return getSharedPreferences(PREFS, Context.MODE_PRIVATE).getFloat(budgetKey(), 0f);
    }

    private void showBudgetDialog() {
        final EditText input = new EditText(this);
        input.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        input.setHint(R.string.budget_hint);
        input.setTextSize(22);
        input.setTypeface(bold());
        input.setTextColor(th.ink);
        input.setHintTextColor(th.muted);
        input.setGravity(Gravity.CENTER);
        input.setSingleLine(true);
        double cur = getBudget();
        if (cur > 0) input.setText(String.format(Locale.CHINA, "%.0f", cur));
        input.setBackground(rounded(th.field, th.rField));
        input.setPadding(dp(14), dp(14), dp(14), dp(14));

        LinearLayout box = new LinearLayout(this);
        box.setPadding(dp(20), dp(6), dp(20), 0);
        box.addView(input);

        final AlertDialog d = dialog()
                .setTitle(getString(R.string.budget_set_title) + " · "
                        + getString(R.string.month_fmt, selYear, selMonth + 1))
                .setView(box)
                .setPositiveButton(R.string.save, null)
                .setNeutralButton(R.string.budget_clear, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface dlg, int w) {
                        getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                                .remove(budgetKey()).apply();
                        refresh();
                    }
                })
                .setNegativeButton(R.string.cancel, null)
                .create();
        d.show();
        d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                double val;
                try {
                    val = Double.parseDouble(input.getText().toString().trim());
                } catch (Exception e) {
                    val = 0;
                }
                if (val > 0) {
                    getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                            .putFloat(budgetKey(), (float) Math.round(val * 100.0) / 100.0f).apply();
                } else {
                    getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                            .remove(budgetKey()).apply();
                }
                d.dismiss();
                refresh();
            }
        });
    }

    // ================= 记一笔 / 编辑 =================

    private void showAddDialog(final Rec editing) {
        dlgEditing = editing;
        dlgImage = editing != null && editing.img != null && editing.img.length() > 0
                ? editing.img : null;
        dlgType = editing != null ? editing.type : T_EXPENSE;

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(4), dp(20), 0);

        final TextView[] typeViews = new TextView[2];
        LinearLayout typeRow = new LinearLayout(this);
        typeRow.setOrientation(LinearLayout.HORIZONTAL);
        typeRow.setBackground(rounded(th.field, th.rField));
        typeRow.setPadding(dp(4), dp(4), dp(4), dp(4));
        for (int i = 0; i < 2; i++) {
            final int t = i;
            TextView tv = new TextView(this);
            tv.setText(i == 0 ? R.string.type_expense : R.string.type_income);
            tv.setTextSize(15);
            tv.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(42), 1f);
            lp.setMargins(i == 0 ? 0 : dp(4), 0, i == 0 ? dp(4) : 0, 0);
            tv.setLayoutParams(lp);
            typeViews[i] = tv;
            typeRow.addView(tv);
        }
        box.addView(typeRow);

        final EditText amount = new EditText(this);
        amount.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        amount.setHint(R.string.hint_amount);
        amount.setTextSize(TypedValue.COMPLEX_UNIT_SP, 34);
        amount.setTypeface(bold());
        amount.setTextColor(th.ink);
        amount.setHintTextColor(th.muted);
        amount.setGravity(Gravity.CENTER);
        amount.setBackground(rounded(th.field, th.rField));
        amount.setPadding(dp(12), dp(14), dp(12), dp(14));
        if (editing != null) {
            amount.setText(String.format(Locale.CHINA, "%.2f", editing.amount));
        }
        amount.setOnFocusChangeListener(new View.OnFocusChangeListener() {
            public void onFocusChange(View v, boolean hasFocus) {
                amount.setHint(hasFocus ? "" : getString(R.string.hint_amount));
            }
        });
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        alp.topMargin = dp(12);
        box.addView(amount, alp);

        final TextView[] cats = new TextView[catsExp.length];
        final LinearLayout chipBox = new LinearLayout(this);
        chipBox.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams chLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        chLp.topMargin = dp(12);
        box.addView(chipBox, chLp);

        final int[] selCat = {editing != null ? editing.cat : 0};
        final Activity self = this;
        final Runnable rebuildCats = new Runnable() {
            public void run() {
                chipBox.removeAllViews();
                for (int i = 0; i < catsExp.length; i++) {
                    final int idx = i;
                    TextView t = new TextView(self);
                    t.setText(iconOf(dlgType, i) + " " + catOf(dlgType, i));
                    t.setTextSize(13);
                    t.setGravity(Gravity.CENTER);
                    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(46), 1f);
                    lp.setMargins(dp(3), 0, dp(3), 0);
                    t.setLayoutParams(lp);
                    t.setOnClickListener(new View.OnClickListener() {
                        public void onClick(View v) {
                            selCat[0] = idx;
                            paintCatChips(chipBox, dlgType, idx);
                        }
                    });
                    cats[i] = t;
                    chipBox.addView(t);
                }
                paintCatChips(chipBox, dlgType, selCat[0]);
            }
        };

        final Runnable paintTypes = new Runnable() {
            public void run() {
                for (int i = 0; i < 2; i++) {
                    boolean on = i == dlgType;
                    typeViews[i].setBackground(rounded(on ? th.surface : 0x00000000, th.rChip));
                    typeViews[i].setElevation(on ? dp(1) : 0);
                    typeViews[i].setTextColor(on ? th.ink : th.muted);
                    typeViews[i].setTypeface(on ? bold() : Typeface.DEFAULT);
                }
                if (selCat[0] >= catsExp.length) selCat[0] = catsExp.length - 1;
                rebuildCats.run();
            }
        };
        for (int i = 0; i < 2; i++) {
            final int t = i;
            typeViews[i].setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    dlgType = t;
                    selCat[0] = 0;
                    paintTypes.run();
                }
            });
        }
        paintTypes.run();

        final EditText note = new EditText(this);
        note.setHint(R.string.hint_note);
        note.setTextSize(15);
        note.setTextColor(th.ink);
        note.setHintTextColor(th.muted);
        note.setSingleLine(true);
        note.setBackground(rounded(th.field, th.rField));
        note.setPadding(dp(14), dp(12), dp(14), dp(12));
        if (editing != null && editing.note != null) note.setText(editing.note);
        LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        nlp.topMargin = dp(12);
        box.addView(note, nlp);

        // 日期行（设计稿：记一笔里可以直接改日期）
        dlgDate = editing != null ? of(editing.ts) : Calendar.getInstance();
        final TextView dateSub = tv(dateTimeText(dlgDate), 12.5f, th.ink, false);
        final LinearLayout dateRow = new LinearLayout(this);
        dateRow.setOrientation(LinearLayout.HORIZONTAL);
        dateRow.setGravity(Gravity.CENTER_VERTICAL);
        dateRow.setPadding(dp(14), dp(12), dp(14), dp(12));
        dateRow.setBackground(rounded(th.field, th.rField));
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dlp.topMargin = dp(12);
        dateRow.setLayoutParams(dlp);
        dateRow.addView(tv("\uD83D\uDCC5", 14, th.muted, false));
        TextView dl = tv(getString(R.string.time_label), 12.5f, th.ink, true);
        dl.setPadding(dp(9), 0, 0, 0);
        dateRow.addView(dl, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        dateRow.addView(dateSub);
        dateRow.addView(tv("\u203A", 15, th.muted, false));
        dateRow.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                showTimeSheet(dateSub);
            }
        });
        ripple(dateRow, th.rField);
        box.addView(dateRow);

        LinearLayout imgRow = new LinearLayout(this);
        imgRow.setOrientation(LinearLayout.HORIZONTAL);
        imgRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ilp.topMargin = dp(12);
        box.addView(imgRow, ilp);

        dlgThumb = new ImageView(this);
        dlgThumb.setScaleType(ImageView.ScaleType.CENTER_CROP);
        dlgThumb.setClipToOutline(true);
        dlgThumb.setBackground(rounded(th.field, 12));
        dlgThumb.setVisibility(View.GONE);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(dp(52), dp(52));
        tlp.rightMargin = dp(10);
        imgRow.addView(dlgThumb, tlp);

        dlgAddBtn = chip(getString(R.string.add_image), th.primarySoft, th.primary, 0);
        dlgAddBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { showAddImageChooser(); }
        });
        imgRow.addView(dlgAddBtn);

        dlgRemoveBtn = new TextView(this);
        dlgRemoveBtn.setText(R.string.remove_image);
        dlgRemoveBtn.setTextSize(12);
        dlgRemoveBtn.setTextColor(th.muted);
        dlgRemoveBtn.setPadding(dp(10), dp(9), 0, dp(9));
        dlgRemoveBtn.setVisibility(View.GONE);
        dlgRemoveBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                dlgImage = null;
                paintDlgImage();
            }
        });
        imgRow.addView(dlgRemoveBtn);
        paintDlgImage();

        // 金额走系统输入法（不再自绘数字键盘）
        amount.setShowSoftInputOnFocus(true);
        amount.setCursorVisible(true);
        amount.setInputType(android.text.InputType.TYPE_CLASS_NUMBER
                | android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL);
        amount.setOnFocusChangeListener(new View.OnFocusChangeListener() {
            public void onFocusChange(View v, boolean has) {
                if (has && sheetDlg != null && sheetDlg.getWindow() != null) {
                    // 系统键盘弹起时把弹层顶上去，别挡住金额和「保存」
                    sheetDlg.getWindow().setSoftInputMode(
                            WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
                }
            }
        });

        LinearLayout foot = new LinearLayout(this);
        foot.setGravity(Gravity.END);
        final TextView saveBtn = pillBtn(getString(R.string.save), true);
        saveBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                saveRecord(amount, note, selCat);
                if (sheetDlg != null) sheetDlg.dismiss();
            }
        });
        if (editing == null) {
            TextView again = pillBtn(getString(R.string.keep_one), false);
            LinearLayout.LayoutParams ap = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT);
            ap.rightMargin = dp(10);
            again.setLayoutParams(ap);
            again.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    saveRecord(amount, note, selCat);
                    if (sheetDlg != null) sheetDlg.dismiss();
                }
            });
            foot.addView(again);
        }
        foot.addView(saveBtn);
        final Dialog dialog = sheet(
                editing == null ? getString(R.string.add_record) : getString(R.string.edit_record),
                box, foot, false);
        dialog.show();
        Window aw = dialog.getWindow();
        if (aw != null) {
            aw.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        }

        dialog.setOnDismissListener(new DialogInterface.OnDismissListener() {
            public void onDismiss(DialogInterface d) {
                dlgThumb = null;
                dlgAddBtn = null;
                dlgRemoveBtn = null;
                dlgImage = null;
                sheetDlg = null;
            }
        });
    }

    /** 保存（新增或编辑），带底部轻提示 + 撤销 */
    private void saveRecord(EditText amount, EditText note, int[] selCat) {
        double val;
        try {
            val = Double.parseDouble(amount.getText().toString().trim());
        } catch (Exception e) {
            Toast.makeText(MainActivity.this, R.string.invalid_amount, Toast.LENGTH_SHORT).show();
            return;
        }
        if (val <= 0 || val > 9999999) {
            Toast.makeText(MainActivity.this, R.string.invalid_amount, Toast.LENGTH_SHORT).show();
            return;
        }
        val = Math.round(val * 100.0) / 100.0;
        long tsNow = System.currentTimeMillis();
        if (dlgDate != null) {
            // 消费时间由「消费时间」弹层决定（不填就是打开弹层那一刻的现在）
            Calendar c = (Calendar) dlgDate.clone();
            c.set(Calendar.SECOND, 0);
            c.set(Calendar.MILLISECOND, 0);
            tsNow = c.getTimeInMillis();
        }
        if (dlgEditing == null) {
            final Rec r = new Rec();
            r.amount = val;
            r.type = dlgType;
            r.cat = selCat[0];
            r.note = note.getText().toString().trim();
            r.img = dlgImage == null ? "" : dlgImage;
            r.ts = tsNow;
            r.book = curBookId();                    // 记到当前账本
            recs.add(r);
            // 新记录若正好被当前筛选挡住（比如在「只看支出」时记了一笔收入），自动回到全部
            int want = r.type == T_INCOME ? 2 : 1;
            if (typeFilter != 0 && typeFilter != want) typeFilter = 0;
            needSort = true;
            saveAsync();
            refresh();
            toastUndo(getString(R.string.saved_toast) + " · -" + money(val) + " " + catOf(r),
                    new Runnable() {
                        public void run() {
                            recs.remove(r);
                            saveAsync();
                            refresh();
                        }
                    });
        } else {
            if (dlgEditing.img != null && dlgEditing.img.length() > 0
                    && !dlgEditing.img.equals(dlgImage)) {
                File old = imageFile(dlgEditing.img);
                if (old.exists()) old.delete();
                thumbs.remove(dlgEditing.img);
            }
            dlgEditing.amount = val;
            dlgEditing.type = dlgType;
            dlgEditing.cat = selCat[0];
            dlgEditing.note = note.getText().toString().trim();
            dlgEditing.img = dlgImage == null ? "" : dlgImage;
            dlgEditing.ts = tsNow;
            needSort = true;
            saveAsync();
            refresh();
            toastUndo(getString(R.string.saved_toast), null);
        }
    }

    /** 消费时间：今天 14:20 / 10月5日 09:12 */
    private String dateTimeText(Calendar c) {
        String hm = String.format(Locale.US, "%02d:%02d",
                c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE));
        if (isSameDay(c, Calendar.getInstance())) return getString(R.string.time_today_fmt, hm);
        return getString(R.string.time_other_fmt, c.get(Calendar.MONTH) + 1,
                c.get(Calendar.DAY_OF_MONTH), hm);
    }

    private static final android.widget.NumberPicker.Formatter TWO_DIGITS =
            new android.widget.NumberPicker.Formatter() {
                public String format(int v) { return String.format(Locale.US, "%02d", v); }
            };

    private void stylePicker(android.widget.NumberPicker p) {
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                p.setDividerDrawable(null);
            }
            for (int i = 0; i < p.getChildCount(); i++) {
                View ch = p.getChildAt(i);
                if (ch instanceof EditText) {
                    EditText e = (EditText) ch;
                    e.setTextColor(th.primary);
                    e.setTextSize(22);
                    e.setTypeface(numTf());
                    e.setBackground(null);
                }
            }
        } catch (Exception ignored) {
        }
    }

    /** 消费时间弹层：今天 / 选日期 + 时·分双滚轮 */
    private void showTimeSheet(final TextView dateSub) {
        if (dead() || dlgDate == null) return;
        final Dialog addDlg = sheetDlg;                       // 记一笔那个弹层，关完要还回去
        final Calendar work = (Calendar) dlgDate.clone();

        final android.widget.NumberPicker hh = new android.widget.NumberPicker(this);
        hh.setMinValue(0);
        hh.setMaxValue(23);
        hh.setValue(work.get(Calendar.HOUR_OF_DAY));
        hh.setFormatter(TWO_DIGITS);
        stylePicker(hh);
        final android.widget.NumberPicker mm = new android.widget.NumberPicker(this);
        mm.setMinValue(0);
        mm.setMaxValue(59);
        mm.setValue(work.get(Calendar.MINUTE));
        mm.setFormatter(TWO_DIGITS);
        stylePicker(mm);

        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);

        final TextView prev = tv(dateTimeText(work), 13, th.ink, true);
        prev.setGravity(Gravity.CENTER);
        c.addView(prev);

        LinearLayout quick = new LinearLayout(this);
        quick.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams qlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        qlp.topMargin = dp(10);
        c.addView(quick, qlp);

        final Runnable sync = new Runnable() {
            public void run() {
                work.set(Calendar.HOUR_OF_DAY, hh.getValue());
                work.set(Calendar.MINUTE, mm.getValue());
                prev.setText(dateTimeText(work));
            }
        };

        TextView todayBtn = chip(getString(R.string.time_today), th.primarySoft, th.primary, 0);
        todayBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                Calendar n = Calendar.getInstance();
                hh.setValue(n.get(Calendar.HOUR_OF_DAY));
                mm.setValue(n.get(Calendar.MINUTE));
                work.setTimeInMillis(n.getTimeInMillis());
                prev.setText(dateTimeText(work));
            }
        });
        LinearLayout.LayoutParams clp1 = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        clp1.rightMargin = dp(8);
        quick.addView(todayBtn, clp1);

        TextView pickDateBtn = chip(getString(R.string.time_pick_date), th.surface, th.ink, th.line);
        pickDateBtn.setGravity(Gravity.CENTER);
        pickDateBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                showDateSheet(work, new Runnable() {
                    public void run() {
                        sync.run();
                    }
                });
            }
        });
        quick.addView(pickDateBtn, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        // 双滚轮（中间浅色高亮带）
        FrameLayout holder = new FrameLayout(this);
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hlp.topMargin = dp(12);
        c.addView(holder, hlp);

        View band = new View(this);
        band.setBackground(rounded(Drawables.withAlpha(th.primary, 26), 12));
        FrameLayout.LayoutParams blp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(44));
        blp.gravity = Gravity.CENTER_VERTICAL;
        holder.addView(band, blp);

        LinearLayout inner = new LinearLayout(this);
        inner.setOrientation(LinearLayout.HORIZONTAL);
        inner.setGravity(Gravity.CENTER);
        inner.addView(hh, new LinearLayout.LayoutParams(0, dp(150), 1f));
        TextView colon = tv(":", 22, th.muted, true);
        inner.addView(colon);
        inner.addView(mm, new LinearLayout.LayoutParams(0, dp(150), 1f));
        holder.addView(inner, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout units = new LinearLayout(this);
        units.setOrientation(LinearLayout.HORIZONTAL);
        TextView uh = tv(getString(R.string.time_hour), 10.5f, th.muted, false);
        uh.setGravity(Gravity.CENTER);
        TextView um = tv(getString(R.string.time_min), 10.5f, th.muted, false);
        um.setGravity(Gravity.CENTER);
        units.addView(uh, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        units.addView(tv("", 10.5f, th.muted, false), new LinearLayout.LayoutParams(dp(14),
                ViewGroup.LayoutParams.WRAP_CONTENT));
        units.addView(um, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        c.addView(units);

        android.widget.NumberPicker.OnValueChangeListener onChg =
                new android.widget.NumberPicker.OnValueChangeListener() {
                    public void onValueChange(android.widget.NumberPicker p, int o, int n) {
                        sync.run();
                    }
                };
        hh.setOnValueChangedListener(onChg);
        mm.setOnValueChangedListener(onChg);

        TextView note = tv(getString(R.string.time_note), 10.5f, th.muted, false);
        note.setLineSpacing(dp(2), 1f);
        LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        nlp.topMargin = dp(8);
        c.addView(note, nlp);

        LinearLayout foot = new LinearLayout(this);
        foot.setGravity(Gravity.END);
        TextView nowBtn = pillBtn(getString(R.string.time_now), false);
        LinearLayout.LayoutParams f1 = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        f1.rightMargin = dp(10);
        nowBtn.setLayoutParams(f1);
        nowBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                Calendar n = Calendar.getInstance();
                hh.setValue(n.get(Calendar.HOUR_OF_DAY));
                mm.setValue(n.get(Calendar.MINUTE));
                work.setTimeInMillis(n.getTimeInMillis());
                prev.setText(dateTimeText(work));
            }
        });
        TextView ok = pillBtn(getString(R.string.ok_btn), true);
        final Dialog[] self = new Dialog[1];      // 关自己：中间开过「选日期」，全局 sheetDlg 已经指向那个已关闭的弹层
        ok.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                work.set(Calendar.HOUR_OF_DAY, hh.getValue());
                work.set(Calendar.MINUTE, mm.getValue());
                work.set(Calendar.SECOND, 0);
                dlgDate.setTimeInMillis(work.getTimeInMillis());
                if (dateSub != null) dateSub.setText(dateTimeText(dlgDate));
                if (self[0] != null) self[0].dismiss();
            }
        });
        foot.addView(nowBtn);
        foot.addView(ok);

        Dialog d = sheet(getString(R.string.time_label), c, foot, false);
        self[0] = d;
        d.setOnDismissListener(new DialogInterface.OnDismissListener() {
            public void onDismiss(DialogInterface dd) { sheetDlg = addDlg; }
        });
        d.show();
    }

    /** 日期文案：今天 / 昨天 / 前天 / 3月5日 */
    private String dateText(Calendar c) {
        Calendar now = Calendar.getInstance();
        Calendar y1 = Calendar.getInstance(); y1.add(Calendar.DAY_OF_YEAR, -1);
        Calendar y2 = Calendar.getInstance(); y2.add(Calendar.DAY_OF_YEAR, -2);
        if (isSameDay(c, now)) return getString(R.string.today);
        if (isSameDay(c, y1)) return getString(R.string.yesterday);
        if (isSameDay(c, y2)) return getString(R.string.day_before);
        return getString(R.string.day_month_fmt, c.get(Calendar.MONTH) + 1,
                c.get(Calendar.DAY_OF_MONTH));
    }

    private static boolean isSameDay(Calendar a, Calendar b) {
        return a.get(Calendar.YEAR) == b.get(Calendar.YEAR)
                && a.get(Calendar.DAY_OF_YEAR) == b.get(Calendar.DAY_OF_YEAR);
    }

    /** 日期弹层：今天/昨天/前天 + 月历（禁选未来） */
    private void showDateSheet(final Calendar target, final Runnable onChange) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);

        LinearLayout quick = new LinearLayout(this);
        quick.setOrientation(LinearLayout.HORIZONTAL);
        String[] labels = {getString(R.string.today), getString(R.string.yesterday),
                getString(R.string.day_before)};
        for (int i = 0; i < 3; i++) {
            final int off = i;
            TextView chip = pillBtn(labels[i], false);
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(0,
                    LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            cp.rightMargin = i < 2 ? dp(8) : 0;
            chip.setLayoutParams(cp);
            chip.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    Calendar n = Calendar.getInstance();
                    n.add(Calendar.DAY_OF_YEAR, -off);
                    target.set(n.get(Calendar.YEAR), n.get(Calendar.MONTH),
                            n.get(Calendar.DAY_OF_MONTH));
                    if (onChange != null) onChange.run();
                    if (sheetDlg != null) sheetDlg.dismiss();
                }
            });
            quick.addView(chip);
        }
        LinearLayout.LayoutParams qlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        qlp.bottomMargin = dp(12);
        c.addView(quick, qlp);

        CalendarView cv = new CalendarView(this);
        if (th.dark) cv.setBackgroundColor(0xFFF3F1EE);
        cv.setMaxDate(System.currentTimeMillis());
        cv.setDate(target.getTimeInMillis(), true, true);
        cv.setOnDateChangeListener(new CalendarView.OnDateChangeListener() {
            public void onSelectedDayChange(CalendarView view, int y, int m, int d) {
                target.set(y, m, d);
                if (onChange != null) onChange.run();
                if (sheetDlg != null) sheetDlg.dismiss();
            }
        });
        // 高度别写死：字体放大 / 6 行月份（如 11 月）最后一行会被裁掉，30 号就看不见了
        cv.setShownWeekCount(6);
        c.addView(cv, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(340)));
        final Dialog prevSheet = sheetDlg;        // 打开日期弹层前是「消费时间」那个弹层，关完要还回去
        Dialog dateDlg = sheet(getString(R.string.sheet_date), c);
        dateDlg.setOnDismissListener(new DialogInterface.OnDismissListener() {
            public void onDismiss(DialogInterface dd) { sheetDlg = prevSheet; }
        });
        dateDlg.show();
    }

    /** 数字键盘：1-9 . 0 ⌫ */
    private View keypad(final EditText target) {
        LinearLayout pad = new LinearLayout(this);
        pad.setOrientation(LinearLayout.VERTICAL);
        String[] keys = {"1", "2", "3", "4", "5", "6", "7", "8", "9", ".", "0", "⌫"};
        for (int r = 0; r < 4; r++) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            if (r > 0) {
                LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                rp.topMargin = dp(7);
                row.setLayoutParams(rp);
            }
            for (int c = 0; c < 3; c++) {
                final String k = keys[r * 3 + c];
                TextView key = keycap(k);
                key.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) {
                        StringBuilder sb = new StringBuilder(target.getText().toString());
                        if ("⌫".equals(k)) {
                            if (sb.length() > 0) sb.deleteCharAt(sb.length() - 1);
                        } else if (".".equals(k)) {
                            if (sb.indexOf(".") < 0) sb.append(sb.length() == 0 ? "0." : ".");
                        } else {
                            int dot = sb.indexOf(".");
                            if (dot >= 0 && sb.length() - dot > 2) return;
                            if (sb.length() < 9) sb.append(k);
                        }
                        target.setText(sb.toString());
                        target.setSelection(sb.length());
                    }
                });
                LinearLayout.LayoutParams kp2 = new LinearLayout.LayoutParams(0, dp(42), 1f);
                kp2.leftMargin = c == 0 ? 0 : dp(6);
                row.addView(key, kp2);
            }
            pad.addView(row);
        }
        return pad;
    }

    /** 键帽：按主题换形态（方角描边 / 硬投影 / 内凹胶囊 / 圆环 / 高光浮起） */
    private TextView keycap(String label) {
        TextView k = tv(label, 18, th.ink, false);
        k.setGravity(Gravity.CENTER);
        switch (th.rowStyle) {
            case Theme.ROW_TABLE: {
                GradientDrawable g = new GradientDrawable();
                g.setColor(0x00000000);
                g.setStroke(dp(1), th.ink);
                g.setCornerRadius(dp(2));
                k.setBackground(g);
                break;
            }
            case Theme.ROW_HAIR:
                k.setBackground(Drawables.ring(0x00000000, th.line, dp(1)));
                break;
            case Theme.ROW_HARD:
                k.setBackground(Drawables.hard(th.surface, th.ink, dp(4), dp(2), dp(2), dp(2),
                        Drawables.withAlpha(th.ink, 60)));
                break;
            case Theme.ROW_PILL:
                k.setBackground(Drawables.insetCircle(th.surface,
                        Drawables.withAlpha(th.muted, 110), 0xF2FFFFFF));
                break;
            case Theme.ROW_RISE:
                k.setBackground(Drawables.lift(th.surface, dp(10),
                        Drawables.withAlpha(0xFFFFFF, 16), Drawables.withAlpha(0xFFFFFF, 12)));
                break;
            default:
                GradientDrawable g = rounded(th.surface2, 10);
                g.setStroke(dp(1), th.line);
                k.setBackground(g);
                break;
        }
        ripple(k, 10);
        return k;
    }

    private void paintCatChips(LinearLayout box, int type, int selected) {
        for (int i = 0; i < box.getChildCount(); i++) {
            TextView t = (TextView) box.getChildAt(i);
            boolean on = i == selected;
            int bg;
            int fg;
            if (type == T_INCOME) {
                bg = on ? th.income : th.incomeSoft;
                fg = on ? th.onPrimary : th.income;
            } else {
                bg = on ? th.catFg[i] : th.catBg[i];
                fg = on ? th.onPrimary : th.catFg[i];
            }
            t.setBackground(rounded(bg, th.rChip));
            t.setTextColor(fg);
            t.setTypeface(on ? bold() : Typeface.DEFAULT);
        }
    }

    private void paintDlgImage() {
        if (dlgAddBtn == null) return;
        boolean has = dlgImage != null && dlgImage.length() > 0;
        if (has && dlgThumb != null) dlgThumb.setImageBitmap(thumb(dlgImage));
        if (dlgThumb != null) dlgThumb.setVisibility(has ? View.VISIBLE : View.GONE);
        if (dlgRemoveBtn != null) dlgRemoveBtn.setVisibility(has ? View.VISIBLE : View.GONE);
        dlgAddBtn.setText(has ? R.string.change_image : R.string.add_image);
    }

    private void pickImage() {
        Intent it = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        it.addCategory(Intent.CATEGORY_OPENABLE);
        it.setType("image/*");
        try {
            startActivityForResult(it, REQ_PICK_IMAGE);
        } catch (Exception e) {
            Toast.makeText(this, R.string.image_failed, Toast.LENGTH_SHORT).show();
        }
    }

    /** 加图片：给用户「拍照 / 从相册选」两个选项（弹层不关掉「记一笔」，回来还在） */
    private void showAddImageChooser() {
        if (dead()) return;
        final Dialog addDlg = sheetDlg;
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.addView(groupBox(null, new View[]{
                sheetRow("\uD83D\uDCF7", th.field, th.ink, getString(R.string.img_camera),
                        getString(R.string.img_camera_desc), new View.OnClickListener() {
                            public void onClick(View v) {
                                if (sheetDlg != null) sheetDlg.dismiss();
                                pickCamera();
                            }
                        }),
                sheetRow("\uD83D\uDDBC", th.field, th.ink, getString(R.string.img_album),
                        getString(R.string.img_album_desc), new View.OnClickListener() {
                            public void onClick(View v) {
                                if (sheetDlg != null) sheetDlg.dismiss();
                                pickImage();
                            }
                        })
        }));
        Dialog d = sheet(getString(R.string.img_pick_title), c);
        d.setOnDismissListener(new DialogInterface.OnDismissListener() {
            public void onDismiss(DialogInterface dd) { sheetDlg = addDlg; }
        });
        d.show();
    }

    /** 调系统相机。免权限：API29+ 用 MediaStore 输出全尺寸照片，低版本退回相机回传的缩略图 */
    private void pickCamera() {
        try {
            Intent it = new Intent(MediaStore.ACTION_IMAGE_CAPTURE);
            camUri = null;
            if (Build.VERSION.SDK_INT >= 29) {
                ContentValues cv = new ContentValues();
                cv.put(MediaStore.Images.Media.DISPLAY_NAME,
                        "jz_" + System.currentTimeMillis() + ".jpg");
                cv.put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg");
                camUri = getContentResolver().insert(
                        MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), cv);
                if (camUri != null) it.putExtra(MediaStore.EXTRA_OUTPUT, camUri);
            }
            startActivityForResult(it, REQ_CAMERA);
        } catch (Exception e) {
            Toast.makeText(this, R.string.img_camera_failed, Toast.LENGTH_SHORT).show();
        }
    }

    /** 相机回传的缩略图（低版本没 EXTRA_OUTPUT 时走这条）直接落盘 */
    private String importBitmap(Bitmap b) throws Exception {
        String name = "cam_" + System.currentTimeMillis() + ".jpg";
        File f = imageFile(name);
        FileOutputStream fo = new FileOutputStream(f);
        try {
            b.compress(Bitmap.CompressFormat.JPEG, 88, fo);
        } finally {
            try { fo.close(); } catch (Exception ignored) { }
        }
        return name;
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == REQ_EXPORT_ZIP || req == REQ_EXPORT_CSV || req == REQ_IMPORT
                || req == REQ_BG_IMAGE || req == REQ_BG_VIDEO || req == REQ_RECOG) {
            pickerOpen = false;
        }
        if (req == REQ_EXPORT_ZIP || req == REQ_EXPORT_CSV) {
            if (res != RESULT_OK || data == null || data.getData() == null) return;
            handleExport(data.getData(), req == REQ_EXPORT_ZIP);
            return;
        }
        if (req == REQ_IMPORT) {
            if (res != RESULT_OK || data == null || data.getData() == null) return;
            handleImport(data.getData());
            return;
        }
        if (req == REQ_BOOK_ICON) {
            pickerOpen = false;
            if (res == RESULT_OK && data != null && data.getData() != null) saveBookIcon(data.getData());
            return;
        }
        if (req == REQ_BG_IMAGE || req == REQ_BG_VIDEO) {
            if (res != RESULT_OK || data == null || data.getData() == null) return;
            handleBgPick(data.getData(), req == REQ_BG_VIDEO);
            return;
        }
        if (req == REQ_RECOG) {
            if (res != RESULT_OK || data == null || data.getData() == null) return;
            recognizeBill(data.getData());
            return;
        }
        if (req != REQ_PICK_IMAGE && req != REQ_CAMERA) return;
        if (req == REQ_CAMERA) {
            if (res != RESULT_OK) {
                cleanupCam();
                return;
            }
            Toast.makeText(this, R.string.image_processing, Toast.LENGTH_SHORT).show();
            final Uri out = camUri;
            Bitmap thumb = null;
            try {
                if (data != null && data.getExtras() != null) {
                    thumb = (Bitmap) data.getExtras().get("data");
                }
            } catch (Exception ignored) {
            }
            final Bitmap bt = thumb;
            IO.execute(new Runnable() {
                public void run() {
                    String name = null;
                    try {
                        if (out != null) name = importImage(out);
                        else if (bt != null) name = importBitmap(bt);
                    } catch (Exception ignored) {
                    }
                    final String fn = name;
                    runOnUiThread(new Runnable() {
                        public void run() {
                            if (fn == null) {
                                Toast.makeText(MainActivity.this, R.string.image_failed,
                                        Toast.LENGTH_SHORT).show();
                                return;
                            }
                            dlgImage = fn;
                            paintDlgImage();
                        }
                    });
                    cleanupCam();
                }
            });
            return;
        }
        if (res != RESULT_OK || data == null || data.getData() == null) return;
        final Uri uri = data.getData();
        Toast.makeText(this, R.string.image_processing, Toast.LENGTH_SHORT).show();
        IO.execute(new Runnable() {
            public void run() {
                String name = null;
                try {
                    name = importImage(uri);
                } catch (Exception ignored) {
                }
                final String fn = name;
                runOnUiThread(new Runnable() {
                    public void run() {
                        if (fn == null) {
                            Toast.makeText(MainActivity.this, R.string.image_failed, Toast.LENGTH_SHORT).show();
                            return;
                        }
                        dlgImage = fn;
                        paintDlgImage();
                    }
                });
            }
        });
    }

    /** 相机临时条目用完就删（别在系统相册里留垃圾） */
    private void cleanupCam() {
        if (camUri == null) return;
        try {
            getContentResolver().delete(camUri, null, null);
        } catch (Exception ignored) {
        }
        camUri = null;
    }

    private String importImage(Uri uri) throws Exception {
        InputStream in = getContentResolver().openInputStream(uri);
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        BitmapFactory.decodeStream(in, null, o);
        if (in != null) in.close();
        int max = 1600;
        int s = 1;
        while (o.outWidth / s > max || o.outHeight / s > max) s *= 2;
        InputStream in2 = getContentResolver().openInputStream(uri);
        BitmapFactory.Options o2 = new BitmapFactory.Options();
        o2.inSampleSize = s;
        Bitmap bmp = BitmapFactory.decodeStream(in2, null, o2);
        if (in2 != null) in2.close();
        if (bmp == null) return null;
        File dir = new File(getFilesDir(), IMG_DIR);
        if (!dir.exists()) dir.mkdirs();
        String name = "img_" + System.currentTimeMillis() + ".jpg";
        FileOutputStream out = new FileOutputStream(new File(dir, name));
        bmp.compress(Bitmap.CompressFormat.JPEG, 85, out);
        out.close();
        bmp.recycle();
        return name;
    }

    private void showImage(String name) {
        Bitmap b = decodeImage(name, 1080, false);
        if (b == null) {
            Toast.makeText(this, R.string.image_failed, Toast.LENGTH_SHORT).show();
            return;
        }
        ImageView iv = new ImageView(this);
        iv.setAdjustViewBounds(true);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        iv.setImageBitmap(b);
        dialog().setView(iv).setPositiveButton(R.string.got_it, null).show();
    }

    // ================= 入账信息 =================

    private void showDetail(final Rec r) {
        Calendar c = of(r.ts);
        boolean income = r.type == T_INCOME;

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(22), dp(4), dp(22), dp(2));

        TextView amt = new TextView(this);
        amt.setText(income
                ? getString(R.string.plus_amount_fmt, money(r.amount))
                : getString(R.string.minus_amount_fmt, money(r.amount)));
        amt.setTextSize(34);
        amt.setTypeface(numTf());
        amt.setTextColor(income ? th.income : th.ink);
        amt.setGravity(Gravity.CENTER);
        box.addView(amt);

        box.addView(detailRow(getString(R.string.detail_type),
                income ? getString(R.string.type_income) : getString(R.string.type_expense)));
        box.addView(detailRow(getString(R.string.detail_cat), iconOf(r) + " " + catOf(r)));
        box.addView(detailRow(getString(R.string.detail_note),
                r.note == null || r.note.length() == 0 ? getString(R.string.detail_none) : r.note));
        box.addView(detailRow(getString(R.string.detail_time), getString(R.string.time_full_fmt,
                c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH),
                c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE))));

        if (r.img != null && r.img.length() > 0 && imageFile(r.img).exists()) {
            box.addView(detailRow(getString(R.string.detail_image), getString(R.string.detail_tap_image)));
            ImageView iv = new ImageView(this);
            iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            iv.setClipToOutline(true);
            iv.setBackground(rounded(th.field, 14));
            Bitmap b = decodeImage(r.img, dp(200), false);
            if (b != null) iv.setImageBitmap(b);
            LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(180));
            ilp.topMargin = dp(8);
            iv.setLayoutParams(ilp);
            iv.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { showImage(r.img); }
            });
            box.addView(iv);
        }

        LinearLayout foot = new LinearLayout(this);
        foot.setGravity(Gravity.END);
        TextView delBtn = pillBtn(getString(R.string.delete_this), false);
        delBtn.setTextColor(th.negative);
        delBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                if (sheetDlg != null) sheetDlg.dismiss();
                confirmDelete(r);
            }
        });
        TextView editBtn = pillBtn(getString(R.string.edit), false);
        LinearLayout.LayoutParams ep = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        ep.rightMargin = dp(10);
        editBtn.setLayoutParams(ep);
        editBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                if (sheetDlg != null) sheetDlg.dismiss();
                showAddDialog(r);
            }
        });
        foot.addView(delBtn);
        foot.addView(editBtn);
        sheet(getString(R.string.detail_title), box, foot, false).show();
    }

    private View detailRow(String label, String value) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.TOP);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(12);
        row.setLayoutParams(lp);

        TextView l = new TextView(this);
        l.setText(label);
        l.setTextSize(14);
        l.setTextColor(th.muted);
        l.setWidth(dp(56));
        row.addView(l);

        TextView v = new TextView(this);
        v.setText(value);
        v.setTextSize(15);
        v.setTextColor(th.ink);
        row.addView(v, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        return row;
    }

    /** 删除确认：居中弹窗 + 破坏性红 + 按钮竖排；删除后可撤销 */
    private void confirmDelete(final Rec r) {
        alert("\uD83D\uDDD1", getString(R.string.del_title), getString(R.string.del_msg),
                getString(R.string.act_delete), getString(R.string.cancel),
                new View.OnClickListener() {
                    public void onClick(View v) {
                        final int idx = recs.indexOf(r);
                        if (idx < 0) return;
                        recs.remove(idx);
                        if (r.img != null && r.img.length() > 0) {
                            thumbs.remove(r.img);
                        }
                        needSort = true;
                        saveAsync();
                        refresh();
                        toastUndo(getString(R.string.toast_deleted), new Runnable() {
                            public void run() {
                                recs.add(Math.min(idx, recs.size()), r);
                                needSort = true;
                                saveAsync();
                                refresh();
                            }
                        });
                    }
                }).show();
    }

    private void confirmDeleteLegacy(final Rec r) {
        dialog()
                .setTitle(R.string.delete_title)
                .setMessage(R.string.delete_msg)
                .setPositiveButton(R.string.delete_ok, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        recs.remove(r);
                        if (r.img != null && r.img.length() > 0) {
                            File f = imageFile(r.img);
                            if (f.exists()) f.delete();
                            thumbs.remove(r.img);
                        }
                        saveAsync();
                        refresh();
                        Toast.makeText(MainActivity.this, R.string.toast_deleted, Toast.LENGTH_SHORT).show();
                    }
                })
                .setNegativeButton(R.string.got_it, null)
                .show();
    }

    // ================= 备份 / 导入 / 导出 =================

    private void showBackupDialog() {
        final AlertDialog[] ref = new AlertDialog[1];
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(6), dp(20), dp(2));

        TextView sub = new TextView(this);
        sub.setText(R.string.backup_sub);
        sub.setTextSize(12);
        sub.setTextColor(th.muted);
        sub.setLineSpacing(dp(3), 1f);
        box.addView(sub);

        TextView bsub = new TextView(this);
        bsub.setText(getString(R.string.backup_book_fmt, books().size()));
        bsub.setTextSize(11.5f);
        bsub.setTextColor(th.primary);
        LinearLayout.LayoutParams bsp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bsp.topMargin = dp(6);
        box.addView(bsub, bsp);

        box.addView(actionRow(getString(R.string.btn_export_zip), new View.OnClickListener() {
            public void onClick(View v) { if (ref[0] != null) ref[0].dismiss(); startExport(true); }
        }));
        box.addView(actionRow(getString(R.string.btn_export_csv), new View.OnClickListener() {
            public void onClick(View v) { if (ref[0] != null) ref[0].dismiss(); startExport(false); }
        }));
        box.addView(actionRow(getString(R.string.btn_import), new View.OnClickListener() {
            public void onClick(View v) { if (ref[0] != null) ref[0].dismiss(); startImport(); }
        }));
        box.addView(actionRow(getString(R.string.restore_find_row), new View.OnClickListener() {
            public void onClick(View v) { if (ref[0] != null) ref[0].dismiss(); pickBackupFile(); }
        }));

        AlertDialog d = dialog().setTitle(R.string.backup_title).setView(box)
                .setPositiveButton(R.string.close_btn, null).create();
        ref[0] = d;
        d.show();
    }

    private TextView actionRow(String text, View.OnClickListener l) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(14.5f);
        t.setTypeface(bold());
        t.setTextColor(th.ink);
        t.setPadding(dp(16), dp(15), dp(16), dp(15));
        GradientDrawable g = rounded(th.field, th.rField);
        g.setStroke(dp(1), th.line);   // 一律描边：frost 主题的 line 是深色半透明，正好当玻璃边缘
        t.setBackground(g);
        t.setOnClickListener(l);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(10);
        t.setLayoutParams(lp);
        return t;
    }

    private String stamp() {
        return new SimpleDateFormat("yyyyMMdd_HHmm", Locale.CHINA).format(new Date());
    }

    private boolean pickerOpen = false;      // 导入/导出选择器防重入（连点会拉起两个选择器）

    private void startExport(boolean zip) {
        if (pickerOpen) return;
        pickerOpen = true;
        try {
            Intent it = new Intent(Intent.ACTION_CREATE_DOCUMENT);
            it.addCategory(Intent.CATEGORY_OPENABLE);
            it.setType(zip ? "application/zip" : "text/csv");
            it.putExtra(Intent.EXTRA_TITLE,
                    (zip ? "小账记备份_" : "小账记_") + curBook().name + "_" + stamp()
                            + (zip ? ".zip" : ".csv"));
            startActivityForResult(it, zip ? REQ_EXPORT_ZIP : REQ_EXPORT_CSV);
        } catch (Exception e) {
            pickerOpen = false;
            Toast.makeText(this, R.string.export_failed, Toast.LENGTH_SHORT).show();
        }
    }

    private void startImport() {
        if (pickerOpen) return;
        pickerOpen = true;
        try {
            Intent it = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            it.addCategory(Intent.CATEGORY_OPENABLE);
            it.setType("*/*");
            it.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{
                    "application/zip", "application/x-zip-compressed", "application/octet-stream",
                    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                    "application/vnd.ms-excel",
                    "text/csv", "text/comma-separated-values", "text/plain"});
            startActivityForResult(it, REQ_IMPORT);
        } catch (Exception e) {
            pickerOpen = false;
            Toast.makeText(this, R.string.import_failed, Toast.LENGTH_SHORT).show();
        }
    }

    private void handleExport(final Uri uri, final boolean zip) {
        Toast.makeText(this, R.string.exporting, Toast.LENGTH_SHORT).show();
        final List<Rec> snap = new ArrayList<>(recs);   // 一个备份装全部账本
        IO.execute(new Runnable() {
            public void run() {
                boolean ok = false;
                try {
                    OutputStream os = getContentResolver().openOutputStream(uri);
                    if (os != null) {
                        try {
                            if (zip) writeBackup(os, snap); else writeCsv(os, snap);
                            os.flush();
                            ok = true;
                        } finally {
                            try { os.close(); } catch (Exception ignored) { }
                        }
                    }
                } catch (Exception ignored) {
                }
                final boolean done = ok;
                runOnUiThread(new Runnable() {
                    public void run() {
                        Toast.makeText(MainActivity.this, done
                                ? getString(R.string.export_done_fmt, snap.size())
                                : getString(R.string.export_failed), Toast.LENGTH_LONG).show();
                    }
                });
            }
        });
    }

    private void handleImport(final Uri uri) {
        Toast.makeText(this, R.string.importing, Toast.LENGTH_SHORT).show();
        IO.execute(new Runnable() {
            public void run() {
                try {
                    byte[] data = null;
                    try {
                        data = readAll(uri);
                    } catch (TooBigException tb) {
                        fail(R.string.import_too_big);      // 提示准确原因（审查 2-L3）
                        return;
                    } catch (Exception ignored) {
                    }
                    if (data == null || data.length == 0) {
                        fail(R.string.import_failed);
                        return;
                    }
                    if (data.length > MAX_IMPORT) {
                        fail(R.string.import_too_big);
                        return;
                    }
                    if (isZip(data)) {
                        if (isXlsxZip(data)) {          // 微信新版账单是 .xlsx（也是 zip）
                            final List<Rec> parsed = new ArrayList<>();
                            final int[] st = parseBillText(readXlsx(data), parsed);
                            runOnUiThread(new Runnable() {
                                public void run() {
                                    if (parsed.isEmpty()) {
                                        Toast.makeText(MainActivity.this, R.string.import_none,
                                                Toast.LENGTH_LONG).show();
                                    } else {
                                        applyBillImport(parsed, st[0], st[1]);
                                    }
                                }
                            });
                            return;
                        }
                        final Backup bk = readBackup(data);
                        runOnUiThread(new Runnable() {
                            public void run() {
                                if (bk == null) {
                                    Toast.makeText(MainActivity.this, R.string.restore_failed,
                                            Toast.LENGTH_LONG).show();
                                } else {
                                    askRestore(bk);
                                }
                            }
                        });
                    } else {
                        final List<Rec> parsed = new ArrayList<>();
                        final int[] st = parseBillText(decodeSmart(data), parsed);
                        runOnUiThread(new Runnable() {
                            public void run() {
                                if (parsed.isEmpty()) {
                                    Toast.makeText(MainActivity.this, R.string.import_none,
                                            Toast.LENGTH_LONG).show();
                                } else {
                                    applyBillImport(parsed, st[0], st[1]);
                                }
                            }
                        });
                    }
                } catch (Throwable t) {          // 解析任何异常都不许把 IO 线程带崩
                    Log.w(PERF, "import failed: " + t);
                    fail(R.string.import_failed);
                }
            }
        });
    }

    private void fail(final int str) {
        runOnUiThread(new Runnable() {
            public void run() {
                Toast.makeText(MainActivity.this, str, Toast.LENGTH_LONG).show();
            }
        });
    }

    // ---------- 组装备份 / 表格 ----------

    private void writeBackup(OutputStream os, List<Rec> list) throws Exception {
        ZipOutputStream z = new ZipOutputStream(new BufferedOutputStream(os));
        try {
            z.putNextEntry(new ZipEntry("data.json"));
            z.write(serialize(list).getBytes("UTF-8"));
            z.closeEntry();

            // 账本信息：全部账本一起写（一个备份包含所有账本，各自记录仍按 b 字段分开）
            z.putNextEntry(new ZipEntry("books.json"));
            z.write(booksRaw().getBytes("UTF-8"));
            z.closeEntry();

            // 附一份人看得懂的说明：任何解压工具打开都能直接读懂
            z.putNextEntry(new ZipEntry("说明.txt"));
            z.write(("小账记备份\n账本：" + books().size() + " 个\n记录：" + list.size() + " 笔\n"
                    + "时间：" + new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.CHINA).format(new Date())
                    + "\n\ndata.json   全部账本的记录：t=时间戳(毫秒) b=账本id type=0支出/1收入 am=金额 cat=分类 note=备注 img=图片文件名\n"
                    + "books.json  账本（含图标）：一行一条，格式 id<TAB>名字<TAB>图标\n"
                    + "images/     配图原文件\n\n"
                    + "想导回来：打开「小账记」→ 备份 → 导入备份，选这个 zip 就行（多个账本会自动还原到各自账本）。\n").getBytes("UTF-8"));
            z.closeEntry();

            Set<String> names = new HashSet<>();
            int written = 0;
            for (Rec r : list) if (r.img != null && r.img.length() > 0) names.add(r.img);
            for (String n : names) {
                File f = imageFile(n);
                if (!f.exists()) continue;
                z.putNextEntry(new ZipEntry("images/" + n));
                FileInputStream fi = new FileInputStream(f);
                try {
                    copy(fi, z);
                } finally {
                    try { fi.close(); } catch (Exception ignored) { }
                }
                z.closeEntry();
                written++;
            }

            z.putNextEntry(new ZipEntry("info.txt"));
            z.write(("小账记备份\n记录 " + list.size() + " 笔\n图片 " + written + " 张\n导出时间 "
                    + new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.CHINA).format(new Date()) + "\n")
                    .getBytes("UTF-8"));
            z.closeEntry();
            z.finish();
        } finally {
            // 必须 close：ZipOutputStream 内部是 native Deflater，只 finish 不 close 会漏（审查 M4）
            try { z.close(); } catch (Exception ignored) { }
        }
    }

    private void writeCsv(OutputStream os, List<Rec> list) throws Exception {
        List<Rec> copyList = new ArrayList<>(list);
        Collections.sort(copyList, new Comparator<Rec>() {
            public int compare(Rec a, Rec b) { return Long.compare(a.ts, b.ts); }
        });
        SimpleDateFormat d = new SimpleDateFormat("yyyy-MM-dd", Locale.CHINA);
        SimpleDateFormat tm = new SimpleDateFormat("HH:mm:ss", Locale.CHINA);
        StringBuilder sb = new StringBuilder();
        sb.append('\uFEFF').append(getString(R.string.csv_head)).append("\r\n");
        final String cbk = curBookId();
        for (Rec r : copyList) {
            if (!cbk.equals(r.book)) continue;      // 表格只导当前账本
            Date dt = new Date(r.ts);
            sb.append(d.format(dt)).append(',')
              .append(tm.format(dt)).append(',')
              .append(r.type == T_INCOME ? getString(R.string.type_income)
                                         : getString(R.string.type_expense)).append(',')
              .append(csvCell(catOf(r))).append(',')
              .append(moneyPlain(r.amount)).append(',')
              .append(csvCell(r.note == null ? "" : r.note)).append(',')
              .append(csvCell(r.img == null ? "" : r.img)).append("\r\n");
        }
        os.write(sb.toString().getBytes("UTF-8"));
    }

    // ---------- 解析备份 ----------

    static class Backup {
        List<Rec> recs = new ArrayList<>();
        Map<String, byte[]> imgs = new HashMap<>();
        String booksRaw = "";          // 备份里的账本列表（id\t名字，一行一个）
    }

    private Backup readBackup(byte[] data) {
        Backup b = new Backup();
        boolean sawJson = false;
        boolean jsonOk = false;
        ZipInputStream z = null;
        long totalOut = 0;
        long imgTotal = 0;
        int entries = 0;
        int nImg = 0;
        try {
            z = new ZipInputStream(new ByteArrayInputStream(data));
            ZipEntry e;
            while ((e = z.getNextEntry()) != null) {
                if (++entries > MAX_ZIP_ENTRIES) throw new IllegalStateException("too many entries");
                String name = e.getName() == null ? "" : e.getName();
                if (name.endsWith("/")) continue;
                // ① 先看头部声明的大小，超了直接拒绝（一个字节都不读）
                long declared = e.getSize();
                long packed = e.getCompressedSize();
                long cap = MAX_ENTRY;
                if (name.endsWith("data.json")) cap = MAX_JSON;
                else if (name.startsWith("images/")) cap = MAX_IMG_ONE;
                if (declared > cap) throw new IllegalStateException("entry too big: " + name);
                // ② 压缩比异常（1KB 压出 1MB 这种典型炸弹）直接拒绝
                if (declared > 1024 * 1024 && packed > 0 && (double) declared / packed > MAX_RATIO)
                    throw new IllegalStateException("ratio too high: " + name);
                ByteArrayOutputStream bo = new ByteArrayOutputStream();
                byte[] buf = new byte[65536];
                int rd;
                long got = 0;
                while ((rd = z.read(buf)) > 0) {
                    got += rd;
                    totalOut += rd;
                    // ③ 头部谎报也拦得住：边读边算，超了立刻抛
                    if (got > cap || totalOut > MAX_TOTAL_OUT) {
                        throw new IllegalStateException("zip too big");
                    }
                    bo.write(buf, 0, rd);
                }
                byte[] raw = bo.toByteArray();
                if (name.endsWith("data.json")) {
                    sawJson = true;
                    jsonOk = parseRecordsJson(new String(raw, "UTF-8"), b.recs);
                    if (jsonOk && b.recs.size() > MAX_RECS) return null;   // 条数离谱也当坏包
                } else if (name.startsWith("images/")) {
                    String fn = name.substring(name.lastIndexOf('/') + 1);
                    if (fn.length() > 0) {
                        imgTotal += raw.length;
                        if (++nImg > MAX_IMGS || imgTotal > MAX_IMG_TOTAL) return null;   // 图片太多太大
                        b.imgs.put(fn, raw);
                    }
                } else if (name.endsWith("books.json")) {
                    b.booksRaw = new String(raw, "UTF-8");
                }
            }
        } catch (Exception e) {
            return null;
        } finally {
            if (z != null) {
                try { z.close(); } catch (Exception ignored) { }   // Inflater 也要释放
            }
        }
        // 只认「有 data.json 且解析成功」的备份；记录数为 0 的合法备份不算解析失败（审查 L3）
        // 但 data.json 损坏时必须返回 null —— 否则用户点「覆盖」会把本地数据清空（审查 2-S3）
        return (sawJson && jsonOk) ? b : null;
    }

    private void askRestore(final Backup bk) {
        if (dead()) return;
        AlertDialog.Builder b = dialog()
                .setTitle(R.string.restore_title)
                .setMessage(getString(R.string.restore_msg_fmt, bk.recs.size(), recs.size()))
                .setPositiveButton(R.string.merge, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) { applyRestore(bk, true); }
                })
                .setNegativeButton(R.string.cancel, null);
        // 备份里 0 条记录时不提供「覆盖」：坏备份点覆盖会把本地数据清空（审查 2-S3）
        if (bk.recs.size() > 0) {
            b.setNeutralButton(R.string.overwrite, new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, int w) { applyRestore(bk, false); }
            });
        }
        b.show();
    }

    private void applyRestore(final Backup bk, final boolean merge) {
        if (dead()) return;
        Toast.makeText(this, R.string.importing, Toast.LENGTH_SHORT).show();
        IO.execute(new Runnable() {
            public void run() {
                // 先写新图，再删「备份里没有」的旧图：
                // 反过来（先清空再写）中途失败就丢图，且写进去的会被自己删掉（审查 H1 / 3-L2）
                final int imgFail = writeBackupImages(bk.imgs);
                if (!merge) pruneImagesExcept(bk.imgs.keySet());
                runOnUiThread(new Runnable() {
                    public void run() {
                        Set<String> keys = new HashSet<>();
                        if (merge) {
                            for (Rec r : recs) keys.add(keyOf(r));
                        } else {
                            recs.clear();
                            thumbs.evictAll();
                        }
                        // 备份包含全部账本：账本先补齐（含图标），记录保留各自的账本归属
                        mergeBooks(bk.booksRaw);
                        List<Book> bs = books();
                        java.util.Set<String> ids = new java.util.HashSet<String>();
                        for (Book bb : bs) ids.add(bb.id);
                        for (Rec r : bk.recs) if (!ids.contains(r.book)) r.book = bs.get(0).id;
                        int added = addAll(bk.recs, keys);
                        String msg = getString(R.string.restore_done_fmt, added);
                        if (imgFail > 0) msg = msg + "（" + imgFail + " 张图片未恢复）";
                        Toast.makeText(MainActivity.this, msg, Toast.LENGTH_LONG).show();
                    }
                });
            }
        });
    }

    /** Activity 已在销毁流程里（异步回调不能再 show 弹层，否则 BadTokenException 崩） */
    private boolean dead() {
        return isFinishing() || isDestroyed();
    }

    private void applyBillImport(List<Rec> parsed, int total, int skipped) {
        if (dead()) return;
        Set<String> keys = new HashSet<>();
        for (Rec r : recs) keys.add(keyOf(r));
        long maxTs = 0;
        int added = 0;
        for (Rec r : parsed) {
            r.book = curBookId();                    // 账单文件导入到当前账本
            String k = keyOf(r);
            if (keys.contains(k)) continue;
            keys.add(k);
            recs.add(r);
            added++;
            if (r.ts > maxTs) maxTs = r.ts;
        }
        // 当前月份一条都没显示（例如账单是上个月的），自动跳到「真正新增」的最新一笔所在月份
        if (added > 0) {
            needSort = true;
            saveAsync();
            if (slots.isEmpty() && maxTs > 0) {
                Calendar c = of(maxTs);
                selYear = c.get(Calendar.YEAR);
                selMonth = c.get(Calendar.MONTH);
                filterYear = -1;
                filterDayOfYear = -1;
                saveViewMonth();
            }
            refresh();
        }
        Toast.makeText(this, getString(R.string.import_bill_done_fmt, total, added,
                skipped + (parsed.size() - added)), Toast.LENGTH_LONG).show();
    }

    /** 追加不重复的记录，返回真正加进去的条数 */
    private int addAll(List<Rec> incoming, Set<String> keys) {
        int added = 0;
        for (Rec r : incoming) {
            String k = keyOf(r);
            if (keys.contains(k)) continue;
            keys.add(k);
            recs.add(r);
            added++;
        }
        if (added > 0) {
            needSort = true;
            saveAsync();
            refresh();
        }
        return added;
    }

    /** 去重键：时间按「秒」归一 —— 手输记录带毫秒、CSV 回灌只到秒，按毫秒比会把同一笔判成两笔（审查 H2） */
    private static String keyOf(Rec r) {
        return (r.book == null ? "0" : r.book) + "|" + (r.ts / 1000) + "|" + r.type + "|"
                + Math.round(r.amount * 100) + "|"
                + (r.note == null ? "" : r.note);
    }

    /** 把备份里的账本并进来：同 id 跳过，缺的按备份里的名字建出来（记录才有归属） */
    private void mergeBooks(String raw) {
        if (raw == null || raw.length() == 0) return;
        List<Book> mine = books();
        boolean changed = false;
        for (String line : raw.split("\n")) {
            if (line.length() == 0) continue;
            int t = line.indexOf('\t');
            if (t <= 0) continue;
            String id = line.substring(0, t);
            String rest = line.substring(t + 1);
            String nm = rest;
            String icon = null;
            int t2 = rest.indexOf('\t');
            if (t2 >= 0) { nm = rest.substring(0, t2); icon = rest.substring(t2 + 1); }
            Book found = null;
            for (Book b : mine) if (b.id.equals(id)) found = b;
            if (found == null) {
                Book nb = new Book();
                nb.id = id;
                nb.name = nm;
                nb.icon = icon;
                mine.add(nb);
                changed = true;
            } else if ((found.icon == null || found.icon.length() == 0)
                    && icon != null && icon.length() > 0) {
                found.icon = icon;
                changed = true;
            }
        }
        if (changed) saveBooks(mine);
    }

    private void wipeAll() {
        recs.clear();
        wipeImageFiles();
        thumbs.evictAll();
    }

    /** 只删磁盘上的图片文件（可在 IO 线程调用） */
    /** 清理无引用的孤儿图片（删除记录只删了引用，磁盘文件会一直累积，审查 3-L1） */
    private void gcImages() {
        try {
            Set<String> used = new HashSet<>();
            for (Rec r : recs) {
                if (r.img != null && r.img.length() > 0) used.add(r.img);
            }
            File[] fs = new File(getFilesDir(), IMG_DIR).listFiles();
            if (fs == null) return;
            int n = 0;
            for (File f : fs) {
                if (!used.contains(f.getName()) && f.delete()) n++;
            }
            if (n > 0) Log.d(PERF, "gc images " + n);
        } catch (Throwable ignored) {
        }
    }

    private void wipeImageFiles() {
        File[] fs = new File(getFilesDir(), IMG_DIR).listFiles();
        if (fs != null) for (File f : fs) f.delete();
    }

    /** 只删备份里没提到的图片（覆盖恢复用，避免「先清空再写」中途失败丢图） */
    private void pruneImagesExcept(Set<String> keep) {
        File[] fs = new File(getFilesDir(), IMG_DIR).listFiles();
        if (fs == null) return;
        for (File f : fs) {
            if (keep != null && keep.contains(f.getName())) continue;
            f.delete();
        }
    }

    private int writeBackupImages(Map<String, byte[]> imgs) {
        if (imgs == null || imgs.isEmpty()) return 0;
        File dir = new File(getFilesDir(), IMG_DIR);
        if (!dir.exists()) dir.mkdirs();
        int fail = 0;
        for (Map.Entry<String, byte[]> en : imgs.entrySet()) {
            File f = new File(dir, en.getKey());
            if (f.exists()) continue;
            try {
                FileOutputStream fo = new FileOutputStream(f);
                fo.write(en.getValue());
                fo.close();
            } catch (Exception e) {
                fail++;                       // 不算静默成功：由调用方汇总提示
                Log.w(PERF, "restore image failed: " + en.getKey() + " " + e);
            }
        }
        return fail;
    }

    // ---------- xlsx 账单（微信新版导出）：xlsx 就是 zip+XML，原生解析不加依赖 ----------

    /** 解压单个 zip 条目为文本，超过 cap 立刻抛 —— 防 xlsx 炸弹（单条解压出 1GB 之类） */
    private static String readStreamCapped(InputStream in, long cap) throws java.io.IOException {
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        byte[] buf = new byte[65536];
        int rd;
        long got = 0;
        while ((rd = in.read(buf)) > 0) {
            got += rd;
            if (got > cap) throw new java.io.IOException("zip entry too big");
            bo.write(buf, 0, rd);
        }
        return bo.toString("UTF-8");
    }

    /** zip 里出现 xl/ 目录就是 xlsx 账单（App 自己的备份包里没有） */
    private boolean isXlsxZip(byte[] data) {
        try {
            ZipInputStream zin = new ZipInputStream(new ByteArrayInputStream(data));
            ZipEntry e;
            boolean xl = false;
            int n = 0;
            while ((e = zin.getNextEntry()) != null && n++ < MAX_ZIP_ENTRIES) {
                if (e.getName().startsWith("xl/")) {
                    xl = true;
                    break;
                }
            }
            zin.close();
            return xl;
        } catch (Throwable t) {
            return false;
        }
    }

    private String readStream(InputStream in) throws Exception {
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        byte[] buf = new byte[65536];
        int n;
        long total = 0;
        while ((n = in.read(buf)) > 0) {
            total += n;
            if (total > MAX_ENTRY) throw new IllegalStateException("entry too big");  // 防 zip 炸弹
            bo.write(buf, 0, n);
        }
        return bo.toString("UTF-8");
    }

    /** xlsx → 制表符分隔的文本（表头、行序都保留），后面交给 parseBillText 同一套逻辑 */
    private String readXlsx(byte[] data) throws Exception {
        List<String> sst = new ArrayList<String>();
        List<String> sheets = new ArrayList<String>();
        ZipInputStream zin = new ZipInputStream(new ByteArrayInputStream(data));
        try {
            ZipEntry e;
            int n = 0;
            while ((e = zin.getNextEntry()) != null && n++ < MAX_ZIP_ENTRIES) {
                String nm = normEntry(e.getName());          // 归一化：去掉 ./ 前缀、统一小写（审查 2-L6）
                if (e.getSize() > MAX_ENTRY) continue;      // 头部就超了：当作没这个条目（防炸弹）
                if ("xl/sharedstrings.xml".equals(nm)) {
                    String x = readStreamCapped(zin, MAX_ENTRY);
                    if (x.length() > 0) sst = xlsxSharedStrings(x);
                } else if (nm.startsWith("xl/worksheets/sheet") && nm.endsWith(".xml")) {
                    sheets.add(readStreamCapped(zin, MAX_ENTRY));
                }
            }
        } finally {
            try { zin.close(); } catch (Exception ignored) { }
        }
        if (sheets.isEmpty()) return "";
        Log.d(PERF, "xlsx sheets=" + sheets.size() + " sst=" + sst.size());
        String best = "";
        for (int i = 0; i < sheets.size(); i++) {            // 多工作表：挑含「收/支」表头的那张（审查 2-M1）
            String t = xlsxSheetToText(sheets.get(i), sst);
            if (t.contains("收/支") || t.contains("交易时间") || t.contains("商品说明")) return t;
            if (best.length() == 0) best = t;
        }
        return best;
    }

    /** zip 条目名归一化：\ → /、去前导 ./ 与 /、转小写 */
    private static String normEntry(String n) {
        if (n == null) return "";
        n = n.replace('\\', '/');
        while (n.startsWith("./")) n = n.substring(2);
        if (n.startsWith("/")) n = n.substring(1);
        return n.toLowerCase();
    }

    private List<String> xlsxSharedStrings(String xml) throws Exception {
        List<String> out = new ArrayList<String>();
        XmlPullParser p = Xml.newPullParser();
        p.setInput(new StringReader(xml));
        StringBuilder cur = null;
        int ev = p.getEventType();
        while (ev != XmlPullParser.END_DOCUMENT) {
            if (ev == XmlPullParser.START_TAG) {
                if ("si".equals(p.getName())) {
                    cur = new StringBuilder();
                } else if ("t".equals(p.getName()) && cur != null) {
                    String txt = p.nextText();
                    if (txt != null) cur.append(txt);
                }
            } else if (ev == XmlPullParser.END_TAG && "si".equals(p.getName()) && cur != null) {
                out.add(cur.toString());
                cur = null;
            }
            ev = p.next();
        }
        return out;
    }

    /** 单元格引用 A12 → 列下标 0；AB3 → 27 */
    private static int xlsxColIndex(String ref) {
        if (ref == null) return -1;
        int v = 0, n = 0;
        for (int i = 0; i < ref.length(); i++) {
            char ch = ref.charAt(i);
            if (ch >= 'A' && ch <= 'Z') {
                v = v * 26 + (ch - 'A' + 1);
                if (++n > 3 || v > 1024) return -1;   // 畸形/超宽引用直接丢弃：否则 colIdx 会算出上亿，row 填充把内存打爆
            } else break;
        }
        return v - 1;
    }

    /** Excel 日期序列号（46311.59986 → 2026-10-16 14:23:48） */
    private static String excelSerial(double v) {
        SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.CHINA);
        f.setTimeZone(TimeZone.getTimeZone("UTC"));
        return f.format(new Date(Math.round((v - 25569.0) * 86400000.0)));
    }

    private String xlsxSheetToText(String xml, List<String> sst) throws Exception {
        StringBuilder out = new StringBuilder();
        XmlPullParser p = Xml.newPullParser();
        p.setInput(new StringReader(xml));
        List<String> row = new ArrayList<String>();
        int colIdx = -1;
        int lastCol = -1;        // 顺序游标：单元格缺 r 属性时用它兜底，避免整格丢弃/错列（审查 2-M3）
        int timeCol = -1;        // 「交易时间」所在列：只对这一列做 Excel 序列号→日期转换
        boolean isStr = false;
        String cellVal = null;
        int ev = p.getEventType();
        while (ev != XmlPullParser.END_DOCUMENT) {
            String tag = p.getName();
            if (ev == XmlPullParser.START_TAG) {
                if ("row".equals(tag)) {
                    row = new ArrayList<String>();
                    lastCol = -1;
                } else if ("c".equals(tag)) {
                    String t = p.getAttributeValue(null, "t");
                    isStr = "s".equals(t) || "inlineStr".equals(t);
                    colIdx = xlsxColIndex(p.getAttributeValue(null, "r"));
                    if (colIdx < 0) colIdx = lastCol + 1;
                    cellVal = null;
                } else if ("v".equals(tag)) {
                    cellVal = p.nextText();
                } else if ("t".equals(tag) && isStr) {
                    cellVal = p.nextText();
                }
            } else if (ev == XmlPullParser.END_TAG) {
                if ("c".equals(tag)) {
                    String v = "";
                    if (cellVal != null) {
                        v = cellVal;
                        if (isStr) {
                            try {
                                v = sst.get((int) Double.parseDouble(cellVal));
                            } catch (Throwable t2) {
                                Log.w(PERF, "xlsx sst idx bad: " + cellVal);   // 字表缺失/越界：留痕，别静默当数字
                                v = "";
                            }
                            // 认表头：「交易时间/日期/时间」在哪列，后面只转这一列
                            if (timeCol < 0 && colIdx >= 0) {
                                String h = norm(v);
                                if ("交易时间".equals(h) || "付款时间".equals(h)
                                        || "交易创建时间".equals(h) || "日期".equals(h)
                                        || "时间".equals(h)) {
                                    timeCol = colIdx;
                                }
                            }
                        } else if (v.matches("[0-9]+(\\.[0-9]+)?")) {
                            double d = Double.parseDouble(v);
                            // 只把「时间列」的 Excel 序列号转成日期；否则 25000 这种金额会被当成日期（审查 2-S2）
                            boolean maybeDate = (timeCol < 0)
                                    ? (d >= 40000 && d <= 52000)
                                    : (colIdx == timeCol && d >= 10000 && d <= 80000);
                            if (maybeDate) v = excelSerial(d);
                        }
                    }
                    if (colIdx >= 0) {
                        while (row.size() <= colIdx) row.add("");
                        row.set(colIdx, v.replace("\t", " ").replace("\n", " ").replace("\r", " "));
                        lastCol = colIdx;
                    }
                    colIdx = -1;
                    cellVal = null;
                    isStr = false;
                } else if ("row".equals(tag)) {
                    boolean any = false;
                    StringBuilder sb = new StringBuilder();
                    for (int i = 0; i < row.size(); i++) {
                        if (row.get(i).trim().length() > 0) any = true;
                        if (i > 0) sb.append('\t');
                        // 加引号包裹：商品/备注里常有逗号，不加会把列切错位
                        sb.append('"').append(row.get(i).replace("\"", "\"\"")).append('"');
                    }
                    if (any) out.append(sb).append('\n');
                }
            }
            ev = p.next();
        }
        return out.toString();
    }

    /** 自测/直接导入：给一个账单文件路径（csv / txt / xlsx） */
    private void importBillFile(final String path) {
        IO.execute(new Runnable() {
            public void run() {
                try {
                    File f = new File(path);
                    if (!f.exists() || f.length() <= 0 || f.length() > MAX_IMPORT) {
                        Log.w(PERF, "billfile skipped, bad size: " + (f.exists() ? f.length() : -1));
                        final String why = !f.exists() ? "billfile: 文件不存在"
                                : (f.length() <= 0 ? "billfile: 文件为空" : "billfile: 文件超过 64MB");
                        runOnUiThread(new Runnable() {          // 自测入口也要有反馈（审查 2-M7）
                            public void run() {
                                if (dead()) return;
                                Toast.makeText(MainActivity.this, why, Toast.LENGTH_LONG).show();
                            }
                        });
                        return;
                    }
                    byte[] data = new byte[(int) f.length()];
                    FileInputStream fi = new FileInputStream(f);
                    int off = 0, n;
                    while (off < data.length && (n = fi.read(data, off, data.length - off)) > 0) off += n;
                    fi.close();
                    final List<Rec> parsed = new ArrayList<Rec>();
                    int[] st;
                    if (isZip(data) && isXlsxZip(data)) st = parseBillText(readXlsx(data), parsed);
                    else st = parseBillText(decodeSmart(data), parsed);
                    Log.d(PERF, "billfile " + path + " parsed=" + parsed.size() + " skip=" + st[1]);
                    final List<Rec> fp = parsed;
                    final int sk = st[1];
                    runOnUiThread(new Runnable() {
                        public void run() {
                            if (fp.isEmpty()) {
                                Toast.makeText(MainActivity.this, R.string.import_none,
                                        Toast.LENGTH_LONG).show();
                            } else {
                                applyBillImport(fp, fp.size(), sk);
                            }
                        }
                    });
                } catch (Throwable t) {
                    Log.w(PERF, "billfile failed: " + t);
                    final String why = "billfile 解析失败: " + t.getClass().getSimpleName();
                    runOnUiThread(new Runnable() {
                        public void run() {
                            if (dead()) return;
                            Toast.makeText(MainActivity.this, why, Toast.LENGTH_LONG).show();
                        }
                    });
                }
            }
        });
    }

    // ---------- 解析账单（微信 / 支付宝 / 本 App 表格） ----------

    /** 返回 {识别条数, 跳过条数}；识别到的记录追加进 out */
    private int[] parseBillText(String text, List<Rec> out) {
        int total = 0, skip = 0;
        if (text == null) return new int[]{0, 0};
        if (text.length() > 32 * 1024 * 1024) {
            text = text.substring(0, 32 * 1024 * 1024);     // 上限：超大文本 split 后内存峰值会翻好几倍（审查 2-M5）
        }
        if (text.length() > 0 && text.charAt(0) == '\uFEFF') text = text.substring(1);
        String[] lines = text.split("\r\n|\n|\r");
        SimpleDateFormat[] fmts = {
                new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.CHINA),
                new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.CHINA),
                new SimpleDateFormat("yyyy-MM-dd", Locale.CHINA)};
        int mode = 0;                       // 1=微信/支付宝账单  2=本 App 导出的表格
        int iIn = -1, iTime = -1, iAmt = -1, iPeer = -1, iItem = -1, iKind = -1;
        int iDate = -1, iClock = -1, iType2 = -1, iCat2 = -1, iNote2 = -1, iImg2 = -1;

        for (String line : lines) {
            if (line == null) continue;
            String s = line.trim();
            if (s.length() == 0) continue;
            if (s.startsWith("---") || s.startsWith("===")) continue;
            List<String> c = splitCsv(s);

            if (mode == 0) {
                int h = firstCol(c, "收/支", "收支");
                if (h >= 0) {
                    mode = 1;
                    iIn = h;
                    iTime = firstCol(c, "交易时间", "付款时间", "交易创建时间");
                    iAmt = firstCol(c, "金额(元)", "金额");
                    iPeer = firstCol(c, "交易对方", "交易对象");
                    iItem = firstCol(c, "商品名称", "商品说明", "商品");
                    iKind = firstCol(c, "交易类型", "类型");
                    continue;
                }
                if (firstCol(c, "日期") >= 0 && firstCol(c, "分类") >= 0) {
                    mode = 2;
                    iDate = firstCol(c, "日期");
                    iClock = firstCol(c, "时间");
                    iType2 = firstCol(c, "类型");
                    iCat2 = firstCol(c, "分类");
                    iAmt = firstCol(c, "金额");
                    iNote2 = firstCol(c, "备注");
                    iImg2 = firstCol(c, "图片");
                    continue;
                }
                continue;
            }

            if (mode == 1) {
                if (iIn < 0 || iAmt < 0) continue;
                String io = col(c, iIn).replace(" ", "");
                if (!"收入".equals(io) && !"支出".equals(io)) {
                    skip++;
                    Log.d(PERF, "skip io=[" + io + "] " + s.substring(0, Math.min(90, s.length())));
                    continue;
                }
                double amt = parseAmount(col(c, iAmt));
                long ts = parseTime(col(c, iTime), fmts);
                if (amt <= 0 || ts <= 0) {
                    skip++;
                    Log.d(PERF, "skip amt=" + amt + " ts=" + ts + " t=[" + col(c, iTime)
                            + "] " + s.substring(0, Math.min(80, s.length())));
                    continue;
                }
                Rec r = new Rec();
                r.amount = Math.round(amt * 100.0) / 100.0;
                r.type = "收入".equals(io) ? T_INCOME : T_EXPENSE;
                r.ts = ts;
                r.img = "";
                String peer = col(c, iPeer);
                String item = col(c, iItem);
                String kind = col(c, iKind);
                if (peer.length() > 0 && item.length() > 0 && !peer.equals(item)) {
                    r.note = peer + getString(R.string.note_sep) + item;
                } else {
                    r.note = peer.length() > 0 ? peer : item;
                }
                r.cat = guessCat(r.type, peer + " " + item + " " + kind);
                out.add(r);
                total++;
            } else {
                if (iAmt < 0 || iType2 < 0) continue;
                String ty = col(c, iType2);
                double amt = parseAmount(col(c, iAmt));
                if (amt <= 0 || ty.length() == 0) { skip++; continue; }
                int type = "收入".equals(ty) ? T_INCOME : T_EXPENSE;
                long ts = parseTime(col(c, iDate) + " " + col(c, iClock), fmts);
                if (ts <= 0) { skip++; continue; }
                Rec r = new Rec();
                r.amount = Math.round(amt * 100.0) / 100.0;
                r.type = type;
                r.ts = ts;
                r.note = col(c, iNote2);
                r.img = col(c, iImg2);
                r.cat = iCat2 >= 0 ? catIndex(type, col(c, iCat2)) : guessCat(type, r.note);
                out.add(r);
                total++;
            }
        }
        Log.d(PERF, "parseBill mode=" + mode + " total=" + total + " skip=" + skip);
        return new int[]{total, skip};
    }

    /** 按关键词猜分类（下标即分类下标），一条都没命中就落到「其他」 */
    private int guessCat(int type, String text) {
        String[][] kw = type == T_INCOME ? kwInc : kwExp;
        String t = text == null ? "" : text.toLowerCase();
        if (kw != null) {
            for (int i = 0; i < kw.length; i++) {
                if (kw[i] == null) continue;
                for (String k : kw[i]) {
                    if (k != null && k.length() > 0 && t.contains(k.toLowerCase())) return i;
                }
            }
        }
        return type == T_INCOME ? Math.max(0, catsIn.length - 1) : Math.max(0, catsExp.length - 1);
    }

    private int catIndex(int type, String name) {
        String[] a = type == T_INCOME ? catsIn : catsExp;
        for (int i = 0; i < a.length; i++) if (a[i].equals(name)) return i;
        return Math.max(0, a.length - 1);
    }

    // ---------- 解析小工具 ----------

    /** 文件超过上限（与「打不开」区分开，好给出准确提示） */
    static class TooBigException extends Exception {
    }

    private byte[] readAll(Uri uri) throws Exception {
        InputStream in = getContentResolver().openInputStream(uri);
        if (in == null) return null;
        try {
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            long total = 0;
            while ((n = in.read(buf)) != -1) {      // 用 != -1：个别 Provider 会返回 0，用 >0 会静默截断（审查 2-L4）
                if (n == 0) continue;
                total += n;
                if (total > MAX_IMPORT) throw new TooBigException();
                bo.write(buf, 0, n);
            }
            return bo.toByteArray();
        } finally {
            try { in.close(); } catch (Exception ignored) { }
        }
    }

    private static boolean isZip(byte[] b) {
        if (b == null || b.length < 4 || b[0] != 'P' || b[1] != 'K') return false;
        int c = b[2] & 0xFF, d = b[3] & 0xFF;      // 完整魔数，避免 PK 开头的文本被误判成 zip（审查 2-L5）
        return (c == 3 && d == 4) || (c == 5 && d == 6) || (c == 7 && d == 8);
    }

    /** 微信导出的 CSV 是 UTF-8，支付宝是 GBK：先按 BOM，再严格 UTF-8，最后回落 GBK */
    private String decodeSmart(byte[] data) {
        if (data == null) return null;
        try {
            if (data.length >= 3 && (data[0] & 0xFF) == 0xEF && (data[1] & 0xFF) == 0xBB
                    && (data[2] & 0xFF) == 0xBF) {
                return new String(data, 3, data.length - 3, "UTF-8");
            }
            if (data.length >= 2 && (data[0] & 0xFF) == 0xFF && (data[1] & 0xFF) == 0xFE) {
                return new String(data, 2, data.length - 2, "UTF-16LE");
            }
            if (data.length >= 2 && (data[0] & 0xFF) == 0xFE && (data[1] & 0xFF) == 0xFF) {
                return new String(data, 2, data.length - 2, "UTF-16BE");
            }
        } catch (Throwable ignored) { }
        try {
            CharsetDecoder d = Charset.forName("UTF-8").newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT);
            return d.decode(ByteBuffer.wrap(data)).toString();
        } catch (Exception e) {
            try {
                return new String(data, "GBK");
            } catch (Exception e2) {
                return null;
            }
        }
    }

    private static void copy(InputStream in, OutputStream out) throws Exception {
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
    }

    private static String col(List<String> c, int i) {
        if (i < 0 || i >= c.size()) return "";
        String s = c.get(i);
        return s == null ? "" : s.trim();
    }

    private static String norm(String s) {
        if (s == null) return "";
        return s.replace("\uFEFF", "").replace("\"", "").replace(" ", "")
                .replace("（", "(").replace("）", ")").replace("：", ":")
                .replace("`", "").trim().toLowerCase();
    }

    private static int firstCol(List<String> c, String... names) {
        for (int i = 0; i < c.size(); i++) {
            String v = norm(c.get(i));
            if (v.length() == 0) continue;
            for (String n : names) if (v.equals(norm(n))) return i;
        }
        return -1;
    }

    /** 极简 CSV 切分：认引号包裹、转义引号，逗号与制表符都当分隔符 */
    private static List<String> splitCsv(String line) {
        List<String> out = new ArrayList<>();
        StringBuilder sb = new StringBuilder();
        boolean q = false;
        for (int i = 0; i < line.length(); i++) {
            char ch = line.charAt(i);
            if (q) {
                if (ch == '"') {
                    if (i + 1 < line.length() && line.charAt(i + 1) == '"') {
                        sb.append('"');
                        i++;
                    } else {
                        q = false;
                    }
                } else {
                    sb.append(ch);
                }
            } else if (ch == '"') {
                q = true;
            } else if (ch == ',' || ch == '\t') {
                out.add(sb.toString());
                sb.setLength(0);
            } else {
                sb.append(ch);
            }
        }
        out.add(sb.toString());
        return out;
    }

    /** "¥1,234.56" / "23.50" / "-13.00" 都能认出正数金额 */
    private static double parseAmount(String s) {
        if (s == null) return 0;
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            if ((ch >= '0' && ch <= '9') || ch == '.') sb.append(ch);
        }
        try {
            return Double.parseDouble(sb.toString());
        } catch (Exception e) {
            return 0;
        }
    }

    private static long parseTime(String s, SimpleDateFormat[] fmts) {
        if (s == null) return 0;
        String t = s.trim().replace("年", "-").replace("月", "-").replace("日", " ").replace("/", "-");
        while (t.contains("  ")) t = t.replace("  ", " ");
        t = t.trim();
        for (SimpleDateFormat f : fmts) {
            try {
                return f.parse(t).getTime();
            } catch (Exception ignored) {
            }
        }
        return 0;
    }

    /** 图片名只留文件名并挡掉 `..`：损坏/恶意备份里的 "i" 不能指到 images/ 之外（审查 L1） */
    private static String baseName(String s) {
        if (s == null) return "";
        int cut = Math.max(s.lastIndexOf('/'), s.lastIndexOf('\\'));
        String t = (cut >= 0 ? s.substring(cut + 1) : s).trim();
        if (t.length() == 0 || t.contains("..")) return "";
        return t;
    }

    private static String csvCell(String s) {
        if (s == null) return "";
        String t = s.replace("\r", " ").replace("\n", " ");
        if (t.indexOf(',') >= 0 || t.indexOf('"') >= 0) {
            return "\"" + t.replace("\"", "\"\"") + "\"";
        }
        return t;
    }

    private static String moneyPlain(double v) {
        return String.format(Locale.CHINA, "%.2f", v);
    }

    // ================= 数据 =================

    private void load() {
        long t0 = System.nanoTime();
        recs.clear();
        parseRecordsJson(getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, ""), recs);
        needSort = true;
        Log.d(PERF, "load " + ms(t0) + "ms n=" + recs.size());
    }

    private boolean parseRecordsJson(String json, List<Rec> out) {
        if (json == null || json.length() == 0) return false;
        try {
            JSONArray arr = new JSONArray(json);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                Rec r = new Rec();
                r.amount = o.optDouble("a", 0);
                r.type = o.optInt("y", T_EXPENSE);
                r.cat = o.optInt("c", 3);
                r.note = o.optString("n", "");
                r.img = baseName(o.optString("i", ""));
                r.ts = o.optLong("t", 0);
                r.book = o.optString("b", "0");          // 老数据没有这个字段 → 归到 0 号账本
                if (r.cat < 0 || r.cat >= catsExp.length) r.cat = catsExp.length - 1;
                out.add(r);
            }
            return true;
        } catch (Throwable t) {
            Log.w(PERF, "parseRecordsJson failed: " + t);   // 解析失败要能让上层区分「坏备份」与「空备份」
            return false;
        }
    }

    /** 主线程只做浅拷贝（微秒级），序列化+落盘都在共享单线程池里；
     *  序号保证「后写的赢」，切主题 recreate() 时旧实例的滞留任务会自我跳过。 */
    private void saveAsync() {
        final long mySeq = ++writeSeq;
        final List<Rec> snap = new ArrayList<>(recs);
        final Context app = getApplicationContext();
        IO.execute(new Runnable() {
            public void run() {
                if (mySeq != writeSeq) return;
                app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                        .putString(KEY, serialize(snap)).apply();
            }
        });
    }

    // ---- 全局防抖：250ms 内的连点只认第一次（只拦"点"，不拦"划"）----
    private long lastTapMs = 0;
    private float downX, downY;
    private long downMs;

    @Override
    public boolean dispatchTouchEvent(android.view.MotionEvent ev) {
        switch (ev.getActionMasked()) {
            case android.view.MotionEvent.ACTION_DOWN:
                downX = ev.getX();
                downY = ev.getY();
                downMs = android.os.SystemClock.uptimeMillis();
                break;
            case android.view.MotionEvent.ACTION_UP: {
                long now = android.os.SystemClock.uptimeMillis();
                boolean isTap = Math.abs(ev.getX() - downX) < dp(14)
                        && Math.abs(ev.getY() - downY) < dp(14)
                        && (now - downMs) < 400;            // 是「点」不是「划」
                if (isTap) {
                    if (now - lastTapMs < 250) return true;   // 连点直接吞掉
                    lastTapMs = now;
                }
                break;
            }
            default:
                break;
        }
        return super.dispatchTouchEvent(ev);
    }

    private void flushSave() {
        writeSeq++;
        // 退出路径必须同步落盘：apply 是异步的，进程可能马上被杀掉（审查 3-M4）
        getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putString(KEY, serialize(recs)).commit();
    }

    private String serialize(List<Rec> list) {
        long t0 = System.nanoTime();
        JSONArray arr = new JSONArray();
        try {
            for (Rec r : list) {
                JSONObject o = new JSONObject();
                o.put("a", r.amount);
                o.put("y", r.type);
                o.put("c", r.cat);
                o.put("n", r.note == null ? "" : r.note);
                o.put("i", r.img == null ? "" : r.img);
                o.put("t", r.ts);
                o.put("b", r.book == null ? "0" : r.book);
                arr.put(o);
            }
        } catch (Exception ignored) {
        }
        String s = arr.toString();
        Log.d(PERF, "serialize " + ms(t0) + "ms n=" + list.size()
                + " thread=" + Thread.currentThread().getName());
        return s;
    }

    // ================= 账本（各账本内容完全独立）=================

    private List<Book> books() {
        List<Book> out = new ArrayList<Book>();
        String raw = p().getString("books", "");
        if (raw.length() > 0) {
            for (String line : raw.split("\n")) {
                if (line.length() == 0) continue;
                int t = line.indexOf('\t');
                if (t <= 0) continue;
                Book b = new Book();
                b.id = line.substring(0, t);
                String rest = line.substring(t + 1);
                int t2 = rest.indexOf('\t');
                if (t2 >= 0) {
                    b.name = rest.substring(0, t2);
                    b.icon = rest.substring(t2 + 1);
                } else {
                    b.name = rest;                       // 老数据只有 id 和名字
                }
                out.add(b);
            }
        }
        if (out.isEmpty()) {
            Book b = new Book();
            b.id = "0";
            b.name = getString(R.string.book_default);
            out.add(b);
            saveBooks(out);
            p().edit().putString("book_cur", "0").apply();
        }
        return out;
    }

    private void saveBooks(List<Book> list) {
        StringBuilder sb = new StringBuilder();
        for (Book b : list) {
            if (sb.length() > 0) sb.append('\n');
            sb.append(b.id).append('\t').append(b.name.replace('\t', ' ').replace('\n', ' '));
            if (b.icon != null && b.icon.length() > 0) sb.append('\t').append(b.icon.replace('\t', ' '));
        }
        p().edit().putString("books", sb.toString()).apply();
    }

    /** 账本列表的可存储形式（备份里也用它，保证导入导出一致） */
    private String booksRaw() {
        return p().getString("books", "");
    }

    private Book curBook() {
        String id = p().getString("book_cur", "0");
        List<Book> bs = books();
        for (Book b : bs) if (b.id.equals(id)) return b;
        Book f = bs.get(0);
        p().edit().putString("book_cur", f.id).apply();
        return f;
    }

    private String curBookId() { return curBook().id; }

    private int bookCount(String id) {
        int n = 0;
        for (Rec r : recs) if (id.equals(r.book)) n++;
        return n;
    }

    /** 当前账本的全部记录（备份/导出用） */
    private List<Rec> bookRecs() {
        List<Rec> out = new ArrayList<Rec>();
        String id = curBookId();
        for (Rec r : recs) if (id.equals(r.book)) out.add(r);
        return out;
    }

    /** 切账本：清掉选择/筛选/搜索，回到该账本默认视图（只看支出） */
    private void setBook(String id) {
        p().edit().putString("book_cur", id).apply();
        sel.clear();
        typeFilter = 1;
        filterYear = -1;
        filterDayOfYear = -1;
        query = "";
        qMin = qMax = -1;
        poolRow.clear();
        poolHead.clear();
        if (selMode) toggleSelMode();
        refresh();
    }

    /** 账本列表行：左侧是图标（emoji 或用户上传的图） */
    private View bookRow(final Book b, String sub, boolean cur, View.OnClickListener l) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(14), dp(12), dp(14), dp(12));
        GradientDrawable bg = rounded(th.surface, th.rCard);
        if (cur) bg.setStroke(dp(2), th.primary);
        row.setBackground(bg);
        row.addView(bookIconView(b, 38));
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        blp.leftMargin = dp(11);
        body.addView(tv(b.name, 15, th.ink, true));
        body.addView(tv(sub, 11.5f, th.muted, false));
        row.addView(body, blp);
        if (cur) {
            TextView tick = tv("\u2713", 13, 0xFFFFFFFF, true);
            tick.setGravity(Gravity.CENTER);
            tick.setBackground(rounded(th.primary, 11));
            LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(dp(22), dp(22));
            row.addView(tick, tlp);
        }
        row.setOnClickListener(l);
        return row;
    }

    /** 换图标：系统表情（一屏 6 列可滚）+ 自己上传 */
    private void showIconPicker(final Book b) {
        if (dead()) return;
        if (sheetDlg != null) { sheetDlg.dismiss(); sheetDlg = null; }
        final String[] EMOJI = {
                "\uD83C\uDF5C", "\uD83C\uDF5A", "\u2615", "\uD83E\uDDCB", "\uD83C\uDF70", "\uD83C\uDF54",
                "\uD83D\uDED2", "\uD83D\uDECD", "\uD83D\uDC55", "\uD83E\uDDF4", "\uD83D\uDC8A", "\uD83E\uDEA5",
                "\uD83D\uDE8C", "\uD83D\uDE87", "\uD83D\uDE97", "\uD83D\uDE95", "\uD83D\uDEB2", "\u26FD",
                "\uD83C\uDFE0", "\uD83D\uDCA1", "\uD83D\uDD27", "\uD83E\uDDF9", "\uD83E\uDEB4", "\uD83D\uDCF1",
                "\uD83D\uDCB0", "\uD83D\uDCB3", "\uD83C\uDFE6", "\uD83E\uDDFE", "\uD83D\uDC8E", "\uD83E\uDDE7",
                "\uD83D\uDC31", "\uD83D\uDC36", "\uD83D\uDC3E", "\uD83D\uDC1F", "\uD83C\uDF38", "\uD83C\uDF40",
                "\uD83C\uDF81", "\uD83C\uDF82", "\uD83C\uDF80", "\uD83C\uDFAE", "\uD83C\uDFB5", "\uD83C\uDFA8",
                "\u2708", "\uD83C\uDFD6", "\uD83C\uDFD4", "\uD83C\uDF0D", "\uD83C\uDFAC", "\uD83C\uDFAB",
                "\uD83D\uDCDA", "\uD83C\uDF93", "\uD83D\uDCBB", "\uD83D\uDCD6", "\uD83C\uDFE5", "\u26BD",
                "\u2B50", "\uD83D\uDD25", "\uD83C\uDF19", "\u2600", "\uD83E\uDD57", "\uD83C\uDF4E",
                "\uD83C\uDF7A", "\uD83E\uDD64", "\uD83E\uDDF8", "\uD83D\uDC76", "\uD83C\uDFAF", "\uD83E\uDDFA"
        };
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);

        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.addView(bookIconView(b, 56));
        LinearLayout hl = new LinearLayout(this);
        hl.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        hlp.leftMargin = dp(12);
        hl.addView(tv(getString(R.string.book_icon_title), 17, th.ink, true));
        hl.addView(tv(getString(R.string.book_icon_sub_fmt, b.name), 11.5f, th.muted, false));
        head.addView(hl, hlp);
        c.addView(head);

        android.widget.GridLayout grid = new android.widget.GridLayout(this);
        grid.setColumnCount(6);
        for (final String e : EMOJI) {
            boolean sel = e.equals(b.iconText());
            TextView cell = tv(e, 21, th.ink, false);
            cell.setGravity(Gravity.CENTER);
            cell.setBackground(rounded(sel ? th.field : th.surface, 14));
            if (sel) ((GradientDrawable) cell.getBackground()).setStroke(dp(2), th.primary);
            android.widget.GridLayout.LayoutParams lp = new android.widget.GridLayout.LayoutParams();
            lp.width = 0;
            lp.height = dp(46);
            lp.columnSpec = android.widget.GridLayout.spec(android.widget.GridLayout.UNDEFINED, 1f);
            lp.setMargins(dp(3), dp(3), dp(3), dp(3));
            cell.setLayoutParams(lp);
            cell.setClickable(true);
            cell.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { applyBookIcon(b, e); }
            });
            grid.addView(cell);
        }
        ScrollView sv = new ScrollView(this);
        sv.setClipToPadding(false);
        sv.addView(grid);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(292));
        slp.topMargin = dp(10);
        c.addView(sv, slp);

        c.addView(groupBox(null, new View[]{
                sheetRow("\uD83D\uDDBC", th.field, th.ink, getString(R.string.book_icon_upload),
                        getString(R.string.book_icon_upload_hint), new View.OnClickListener() {
                            public void onClick(View v) { pickBookIcon(b); }
                        }),
                sheetRow("\u21BA", th.field, th.muted, getString(R.string.book_icon_reset),
                        getString(R.string.book_icon_reset_hint), new View.OnClickListener() {
                            public void onClick(View v) { applyBookIcon(b, null); }
                        })
        }));
        sheet(getString(R.string.book_icon_title), c).show();
    }

    /** 记下图标选择并刷新界面 */
    private void applyBookIcon(Book b, String icon) {
        List<Book> list = books();
        for (Book x : list) if (x.id.equals(b.id)) x.icon = icon;
        saveBooks(list);
        if (sheetDlg != null) { sheetDlg.dismiss(); sheetDlg = null; }
        paintBookChip();
        if (!dead()) refresh();
    }

    private void pickBookIcon(Book b) {
        pendingIconBook = b.id;
        Intent it = new Intent(Intent.ACTION_GET_CONTENT);
        it.setType("image/*");
        it.addCategory(Intent.CATEGORY_OPENABLE);
        try {
            startActivityForResult(Intent.createChooser(it, getString(R.string.book_icon_upload)), REQ_BOOK_ICON);
        } catch (Exception e) {
            Toast.makeText(this, getString(R.string.img_fail), Toast.LENGTH_SHORT).show();
        }
    }

    /** 选好的图裁成方形存下来（512×512 JPEG） */
    private void saveBookIcon(final Uri uri) {
        final String id = pendingIconBook;
        if (id == null) return;
        IO.execute(new Runnable() {
            public void run() {
                boolean ok = false;
                try {
                    InputStream in = getContentResolver().openInputStream(uri);
                    if (in == null) return;
                    byte[] data;
                    {
                        java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
                        byte[] buf = new byte[65536];
                        int rd;
                        long got = 0;
                        while ((rd = in.read(buf)) > 0) {
                            got += rd;
                            if (got > MAX_ENTRY) throw new IllegalStateException("icon too big");
                            bo.write(buf, 0, rd);
                        }
                        in.close();
                        data = bo.toByteArray();
                    }
                    android.graphics.Bitmap bm = android.graphics.BitmapFactory.decodeByteArray(
                            data, 0, data.length);
                    if (bm != null) {
                        int side = Math.min(bm.getWidth(), bm.getHeight());
                        android.graphics.Bitmap sq = android.graphics.Bitmap.createBitmap(bm,
                                (bm.getWidth() - side) / 2, (bm.getHeight() - side) / 2, side, side);
                        android.graphics.Bitmap out = android.graphics.Bitmap.createScaledBitmap(sq, 512, 512, true);
                        java.io.FileOutputStream fo = new java.io.FileOutputStream(bookIconFile(id));
                        try {
                            out.compress(android.graphics.Bitmap.CompressFormat.JPEG, 90, fo);
                        } finally {
                            try { fo.close(); } catch (Exception ignored) { }
                        }
                        if (out != sq) out.recycle();
                        if (sq != bm) sq.recycle();
                        bm.recycle();
                        ok = true;
                    }
                } catch (Exception e) {
                    Log.w(PERF, "save book icon failed: " + e);
                }
                final boolean done = ok;
                runOnUiThread(new Runnable() {
                    public void run() {
                        if (dead()) return;
                        if (done) applyBookIcon(byId(id), "@b" + id + ".jpg");
                        else Toast.makeText(MainActivity.this, getString(R.string.img_fail),
                                Toast.LENGTH_SHORT).show();
                    }
                });
            }
        });
    }

    private Book byId(String id) {
        for (Book b : books()) if (b.id.equals(id)) return b;
        return curBook();
    }

    private void paintBookChip() {
        if (bookChip == null) return;
        Book b = curBook();
        bookChip.setText(b.customImg() ? (" " + b.name + " \u25BE") : (b.iconText() + " " + b.name + " \u25BE"));
        if (b.customImg()) {
            // 自定义图标：塞进 TextView 左侧当 drawable
            try {
                android.graphics.Bitmap bm = android.graphics.BitmapFactory.decodeFile(
                        bookIconFile(b.id).getAbsolutePath());
                if (bm != null) {
                    int sz = dp(16);
                    android.graphics.Bitmap sm = android.graphics.Bitmap.createScaledBitmap(bm, sz, sz, true);
                    android.graphics.drawable.BitmapDrawable d =
                            new android.graphics.drawable.BitmapDrawable(getResources(), sm);
                    bookChip.setCompoundDrawablesRelativeWithIntrinsicBounds(d, null, null, null);
                    bookChip.setCompoundDrawablePadding(dp(4));
                }
            } catch (Exception ignored) { }
        } else {
            bookChip.setCompoundDrawablesRelativeWithIntrinsicBounds(null, null, null, null);
        }
    }

    /** 账本图标的文件（用户上传时裁成方形存这里） */
    private File bookIconFile(String id) {
        File d = new File(getFilesDir(), "bookicon");
        if (!d.exists()) d.mkdirs();
        return new File(d, "b" + id + ".jpg");
    }

    /** 账本图标视图：emoji 或用户上传的图 */
    private View bookIconView(Book b, int sizeDp) {
        int sz = dp(sizeDp);
        if (b.customImg()) {
            ImageView iv = new ImageView(this);
            try {
                android.graphics.BitmapFactory.Options o = new android.graphics.BitmapFactory.Options();
                o.inSampleSize = 2;
                android.graphics.Bitmap bm = android.graphics.BitmapFactory.decodeFile(
                        bookIconFile(b.id).getAbsolutePath(), o);
                if (bm != null) {
                    iv.setImageBitmap(bm);
                    iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
                }
            } catch (Exception ignored) { }
            iv.setBackground(rounded(th.field, 12));
            iv.setClipToOutline(true);
            iv.setOutlineProvider(new android.view.ViewOutlineProvider() {
                public void getOutline(View v, android.graphics.Outline o) {
                    o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), dp(12));
                }
            });
            iv.setLayoutParams(new LinearLayout.LayoutParams(sz, sz));
            return iv;
        }
        TextView t = tv(b.iconText(), sizeDp * 0.5f, th.ink, false);
        t.setGravity(Gravity.CENTER);
        t.setBackground(rounded(th.field, 12));
        t.setLayoutParams(new LinearLayout.LayoutParams(sz, sz));
        return t;
    }

    /** 账本弹层：列表 + 切换 + 新建；当前账本可重命名/删除 */
    private void showBookSheet() {
        if (dead()) return;
        final Book cb = curBook();
        final List<Book> bs = books();
        View[] rows = new View[bs.size() + 1];
        for (int i = 0; i < bs.size(); i++) {
            final Book b = bs.get(i);
            boolean cur = b.id.equals(cb.id);
            String sub = getString(R.string.book_count_fmt, bookCount(b.id))
                    + (cur ? "  ·  " + getString(R.string.book_current) : "");
            rows[i] = bookRow(b, sub, cur, new View.OnClickListener() {
                        public void onClick(View v) {
                            if (sheetDlg != null) sheetDlg.dismiss();
                            if (!b.id.equals(curBookId())) setBook(b.id);
                        }
                    });
        }
        rows[bs.size()] = sheetRow("\uFF0B", th.field, th.primary, getString(R.string.book_new),
                getString(R.string.book_new_hint), new View.OnClickListener() {
                    public void onClick(View v) { askBookName(null); }
                });

        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.addView(groupBox(getString(R.string.book_label), rows));
        c.addView(groupBox(null, new View[]{
                sheetRow("\uD83D\uDDBC", th.field, th.ink, getString(R.string.book_icon_entry),
                        cb.iconText() + "  " + getString(R.string.book_icon_title),
                        new View.OnClickListener() {
                            public void onClick(View v) { showIconPicker(cb); }
                        }),
                sheetRow("\u270E", th.field, th.ink, getString(R.string.book_rename),
                        cb.name, new View.OnClickListener() {
                            public void onClick(View v) { askBookName(cb); }
                        }),
                sheetRow("\uD83D\uDDD1", th.field, th.negative, getString(R.string.book_delete),
                        getString(R.string.book_count_fmt, bookCount(cb.id)),
                        new View.OnClickListener() {
                            public void onClick(View v) { askDeleteBook(cb); }
                        })
        }));
        sheet(getString(R.string.book_label), c).show();
    }

    /** 新建 / 重命名账本 */
    private void askBookName(final Book editing) {
        if (dead()) return;
        if (sheetDlg != null) sheetDlg.dismiss();
        final EditText in = new EditText(this);
        in.setSingleLine(true);
        in.setTextColor(th.ink);
        in.setHintTextColor(th.muted);
        in.setPadding(dp(20), dp(10), dp(20), dp(10));
        if (editing == null) in.setHint(R.string.book_new_hint);
        else in.setText(editing.name);
        dialog().setTitle(editing == null ? R.string.book_new : R.string.book_rename)
                .setView(in)
                .setPositiveButton(R.string.save, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface dd, int w) {
                        String nm = in.getText().toString().trim();
                        if (nm.length() == 0) {
                            Toast.makeText(MainActivity.this, R.string.book_name_empty,
                                    Toast.LENGTH_SHORT).show();
                            return;
                        }
                        for (Book b : books()) {
                            if (editing != null && b.id.equals(editing.id)) continue;
                            if (b.name.equals(nm)) {
                                Toast.makeText(MainActivity.this, R.string.book_name_dup,
                                        Toast.LENGTH_SHORT).show();
                                return;
                            }
                        }
                        List<Book> list = books();
                        if (editing == null) {
                            Book nb = new Book();
                            nb.id = String.valueOf(System.currentTimeMillis());
                            nb.name = nm;
                            list.add(nb);
                            saveBooks(list);
                            setBook(nb.id);
                        } else {
                            for (Book b : list) if (b.id.equals(editing.id)) b.name = nm;
                            saveBooks(list);
                            refresh();
                        }
                    }
                })
                .setNegativeButton(R.string.cancel, null)
                .create().show();
    }

    /** 删除账本：要输入账本名确认，里面的记录一起删 */
    private void askDeleteBook(final Book b) {
        if (dead()) return;
        if (sheetDlg != null) sheetDlg.dismiss();
        final EditText in = new EditText(this);
        in.setSingleLine(true);
        in.setHint(R.string.book_delete_hint);
        in.setTextColor(th.ink);
        in.setHintTextColor(th.muted);
        in.setPadding(dp(20), dp(10), dp(20), dp(10));
        dialog().setTitle(R.string.book_delete)
                .setMessage(getString(R.string.book_delete_msg_fmt, b.name, bookCount(b.id)))
                .setView(in)
                .setPositiveButton(R.string.act_delete, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface dd, int w) {
                        if (!b.name.equals(in.getText().toString().trim())) {
                            Toast.makeText(MainActivity.this, R.string.book_name_mismatch,
                                    Toast.LENGTH_SHORT).show();
                            return;
                        }
                        for (int i = recs.size() - 1; i >= 0; i--) {
                            if (b.id.equals(recs.get(i).book)) recs.remove(i);
                        }
                        List<Book> list = books();
                        for (int i = list.size() - 1; i >= 0; i--) {
                            if (list.get(i).id.equals(b.id)) list.remove(i);
                        }
                        if (list.isEmpty()) {
                            Book nb = new Book();
                            nb.id = "0";
                            nb.name = getString(R.string.book_default);
                            list.add(nb);
                        }
                        saveBooks(list);
                        if (b.id.equals(curBookId())) {
                            p().edit().putString("book_cur", list.get(0).id).apply();
                        }
                        gcImages();
                        saveAsync();
                        refresh();
                    }
                })
                .setNegativeButton(R.string.cancel, null)
                .create().show();
    }

    private void sortDesc() {
        Collections.sort(recs, new Comparator<Rec>() {
            public int compare(Rec a, Rec b) { return Long.compare(b.ts, a.ts); }
        });
    }

    // ================= 小工具 =================

    private boolean inSelectedMonth(Rec r) {
        Calendar c = of(r.ts);
        return c.get(Calendar.YEAR) == selYear && c.get(Calendar.MONTH) == selMonth;
    }

    private boolean matchesDayFilter(Rec r) {
        Calendar c = of(r.ts);
        return c.get(Calendar.YEAR) == filterYear
                && c.get(Calendar.DAY_OF_YEAR) == filterDayOfYear;
    }

    private boolean matchQuery(Rec r) {
        if (qMin >= 0 && r.amount < qMin - 0.0001) return false;
        if (qMax >= 0 && r.amount > qMax + 0.0001) return false;
        if (query.length() == 0) return true;
        String q = query.toLowerCase();
        return catOf(r).toLowerCase().contains(q)
                || (r.note != null && r.note.toLowerCase().contains(q))
                || money(r.amount).contains(q);
    }

    private int monthOfDay(int dayOfYear) {
        Calendar c = Calendar.getInstance();
        c.set(Calendar.YEAR, filterYear);
        c.set(Calendar.DAY_OF_YEAR, dayOfYear);
        return c.get(Calendar.MONTH) + 1;
    }

    private int dayOfDay(int dayOfYear) {
        Calendar c = Calendar.getInstance();
        c.set(Calendar.YEAR, filterYear);
        c.set(Calendar.DAY_OF_YEAR, dayOfYear);
        return c.get(Calendar.DAY_OF_MONTH);
    }

    private String catOf(Rec r) { return catOf(r.type, r.cat); }

    private String catOf(int type, int idx) {
        String[] a = type == T_INCOME ? catsIn : catsExp;
        return a[Math.max(0, Math.min(a.length - 1, idx))];
    }

    private String iconOf(Rec r) { return iconOf(r.type, r.cat); }

    private String iconOf(int type, int idx) {
        String[] a = type == T_INCOME ? iconsIn : iconsExp;
        return a[Math.max(0, Math.min(a.length - 1, idx))];
    }

    private int bgOf(Rec r) {
        return r.type == T_INCOME ? th.incomeSoft : th.catBg[Math.max(0, Math.min(3, r.cat))];
    }

    private int fgOf(Rec r) {
        return r.type == T_INCOME ? th.income : th.catFg[Math.max(0, Math.min(3, r.cat))];
    }

    private File imageFile(String name) {
        return new File(new File(getFilesDir(), IMG_DIR), name);
    }

    /** 缩略图走内存缓存；小图用 RGB_565，省一半内存 */
    private Bitmap thumb(String name) {
        Bitmap b = thumbs.get(name);
        if (b != null) return b;
        b = decodeImage(name, dp(44), true);
        if (b != null) thumbs.put(name, b);
        return b;
    }

    private Bitmap decodeImage(String name, int maxPx, boolean lowMemory) {
        File f = imageFile(name);
        if (!f.exists()) return null;
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(f.getAbsolutePath(), o);
        int s = 1;
        while (o.outWidth / s > maxPx * 2 || o.outHeight / s > maxPx * 2) s *= 2;
        BitmapFactory.Options o2 = new BitmapFactory.Options();
        o2.inSampleSize = s;
        if (lowMemory) o2.inPreferredConfig = Bitmap.Config.RGB_565;
        return BitmapFactory.decodeFile(f.getAbsolutePath(), o2);
    }

    private Calendar of(long ts) {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(ts);
        return c;
    }

    private int dayKey(Rec r) {
        Calendar c = of(r.ts);
        return c.get(Calendar.YEAR) * 1000 + c.get(Calendar.DAY_OF_YEAR);
    }

    private boolean sameDay(Calendar a, Calendar b) {
        return a.get(Calendar.YEAR) == b.get(Calendar.YEAR)
                && a.get(Calendar.DAY_OF_YEAR) == b.get(Calendar.DAY_OF_YEAR);
    }

    private String money(double v) {
        return String.format(Locale.CHINA, "%,.2f", v);
    }

    private long ms(long since) {
        return (System.nanoTime() - since) / 1000000;
    }

    private int dp(float v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private float min(float a, float b) {
        return Math.min(a, b);
    }

    private TextView chip(String text, int bgColor, int fgColor, int strokeColor) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(12.5f);
        t.setTypeface(bold());
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(13), dp(8), dp(13), dp(8));
        GradientDrawable g = rounded(bgColor, th.rChip);
        if (strokeColor != 0) g.setStroke(dp(1), strokeColor);
        t.setBackground(g);
        t.setTextColor(fgColor);
        return t;
    }

    /** 主题决定"粗体"用哪个字面：编辑式主题走衬线，其余走无衬线 */
    private Typeface bold() {
        return th.serif ? Typeface.create(Typeface.SERIF, Typeface.BOLD) : Typeface.DEFAULT_BOLD;
    }

    private void ripple(View v, float radiusDp) {
        v.setForeground(new RippleDrawable(ColorStateList.valueOf(th.ripple), null,
                rounded(0xFFFFFFFF, radiusDp)));
    }

    private GradientDrawable rounded(int color, float radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.RECTANGLE);
        g.setColor(color);
        g.setCornerRadius(dp(radiusDp));
        return g;
    }

    // ================= 长截图识别（离线 OCR）=================

    private void pickRecog() {
        Intent it = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        it.addCategory(Intent.CATEGORY_OPENABLE);
        it.setType("image/*");
        try {
            startActivityForResult(it, REQ_RECOG);
        } catch (Exception e) {
            Toast.makeText(this, R.string.image_failed, Toast.LENGTH_SHORT).show();
        }
    }

    private static volatile boolean recogBusy = false;

    private void recognizeBill(final Uri uri) {
        if (recogBusy) {                      // 连点两次会排队跑两遍、叠两个结果弹层
            Toast.makeText(this, R.string.recog_running, Toast.LENGTH_SHORT).show();
            return;
        }
        recogBusy = true;
        Toast.makeText(this, R.string.recog_running, Toast.LENGTH_LONG).show();
        IO.execute(new Runnable() {
            public void run() {
                final File tmp = new File(getCacheDir(), "recog.png");
                boolean copied = false;
                try {
                    if (tmp.exists()) tmp.delete();   // 先删旧的：拷贝失败时别把上一次的图当成本次结果
                    InputStream in = getContentResolver().openInputStream(uri);
                    if (in == null) throw new IllegalStateException("openInputStream null");
                    FileOutputStream fos = new FileOutputStream(tmp);
                    try {
                        copy(in, fos);
                    } finally {
                        try { fos.close(); } catch (Exception ignored) { }
                        try { in.close(); } catch (Exception ignored) { }
                    }
                    copied = tmp.exists() && tmp.length() > 0;
                } catch (Throwable e) {
                    Log.w(PERF, "recog copy failed: " + e);
                }
                if (!copied) {
                    recogBusy = false;
                    runOnUiThread(new Runnable() {
                        public void run() {
                            Toast.makeText(MainActivity.this, R.string.recog_none,
                                    Toast.LENGTH_LONG).show();
                        }
                    });
                    return;
                }
                try {
                    new BillOCR().run(tmp, new BillOCR.Callback() {
                        public void done(final List<BillOCR.Line> lines, String err) {
                            recogBusy = false;
                            final String e2 = err;
                            runOnUiThread(new Runnable() {     // 解析放 UI 线程：recs 只在主线程被改，避免跨线程读写（审查 3-M3）
                                public void run() {
                                    if (isFinishing() || isDestroyed()) return;
                                    final List<Rec> cands = parseAny(lines);
                                    StringBuilder dbg = new StringBuilder();
                                    for (int i = 0; i < lines.size() && i < 60; i++) {
                                        dbg.append('[').append(lines.get(i).cy).append(']')
                                                .append(lines.get(i).text).append(" | ");
                                    }
                                    Log.d(PERF, "ocr raw:" + dbg);
                                    Log.d(PERF, "ocr lines=" + lines.size() + " cands="
                                            + cands.size() + " err=" + e2);
                                    if (cands.isEmpty()) {
                                        Toast.makeText(MainActivity.this, R.string.recog_none,
                                                Toast.LENGTH_LONG).show();
                                        return;
                                    }
                                    showRecogSheet(cands);
                                }
                            });
                        }
                    });
                } catch (Throwable t) {
                    recogBusy = false;
                    Log.w(PERF, "recog failed: " + t);
                }
            }
        });
    }

    // 便签/手写流水的容错规则：手写把「支出」写成 支生/支少/文生/美生/支虫…，识别会抖
    private static final java.util.regex.Pattern NOTE_ENTRY = java.util.regex.Pattern.compile(
            "(支[^0-9（(、,，。]{0,2}|收[^0-9（(、,，。]{0,2}|文[^0-9（(]{0,2}|美[^0-9（(]{0,2}"
            + "|转[^0-9（(]{0,2}|退[^0-9（(]{0,2})\\s*([0-9]{1,7}(?:\\.[0-9]{1,2})?)"
            + "\\s*(?:[（(]\\s*([^）)]{0,24}?)\\s*[）)])?");
    private static final java.util.regex.Pattern NOTE_DATE = java.util.regex.Pattern.compile(
            "([0-9]{1,2})[.,]([0-9]{1,2})(?![0-9])");
    private static final java.util.regex.Pattern NOTE_DATE_HEAD = java.util.regex.Pattern.compile(
            "^(?![支收文美转退])[^0-9]{0,2}([0-9]{1,2})[.,]([0-9]{1,2})(?![0-9])");
    private static final java.util.regex.Pattern NOTE_DATE_BARE = java.util.regex.Pattern.compile(
            "^[A-Za-z]?([0-9]{1,2})([0-9]{1,2})(?![0-9.])");
    private static final java.util.regex.Pattern NOTE_TOTAL = java.util.regex.Pattern.compile(
            "总[^0-9]{0,3}([0-9]{1,7}(?:\\.[0-9]{1,2})?)");

    // 记账常用词：手写识别常错一个字，用它们纠回来（慢头→馒头、彩桌→彩票、灵菜→买菜…）
    private static final String[] NOTE_WORDS = {
            "买菜", "超市", "菜市场", "水果", "蔬菜", "馒头", "包子", "面条", "米饭", "早餐", "午餐",
            "晚餐", "外卖", "快餐", "牛奶", "鸡蛋", "面包", "零食", "饮料", "奶茶", "咖啡", "雪糕",
            "冰淇淋", "火锅", "烧烤", "彩票", "眼镜", "配眼镜", "衣服", "裤子", "鞋子", "袜子", "内衣",
            "睡衣", "帽子", "包包", "首饰", "耳环", "项链", "理发", "洗澡", "化妆", "护肤品", "洗发水",
            "牙膏", "肥皂", "纸巾", "垃圾袋", "水费", "电费", "燃气费", "话费", "网费", "房租", "物业费",
            "停车费", "加油", "打车", "公交", "地铁", "高铁", "机票", "快递", "药店", "药品", "医院",
            "看病", "拍片", "挂号", "体检", "疫苗", "宠物", "玩具", "游戏", "电影", "门票", "旅游",
            "红包", "转账", "工资", "奖金", "退款", "报销", "利息", "贷款", "还款", "信用卡", "花呗",
            "借呗", "美团", "京东", "拼多多", "淘宝", "天猫", "饿了么", "加油站", "书店", "学费", "书本",
            "文具", "健身", "游泳", "麻将", "香烟", "啤酒", "白酒", "礼物", "捐款", "打印", "复印"
    };

    /** 清理+纠正识别出的商户/备注：去标点、繁转简、按记账常用词纠「一字之差」 */
    private String cleanNote(String s) {
        if (s == null) return "";
        String t = s.replaceAll("[^0-9A-Za-z\\u4e00-\\u9fff]", "");
        if (t.length() > 12) t = t.substring(0, 12);
        if (t.length() == 0) return "";
        t = toSimplified(t);
        if (t.length() < 2) return t;
        for (int i = 0; i < NOTE_WORDS.length; i++) if (t.equals(NOTE_WORDS[i])) return t;
        for (int i = 0; i < NOTE_WORDS.length; i++) {   // 「吾悦超市」这类尾部含常用词 → 保留
            String w = NOTE_WORDS[i];
            if (w.length() >= 2 && t.length() > w.length() && t.endsWith(w)) return t;
        }
        for (int i = 0; i < NOTE_WORDS.length; i++) {   // 一字之差且首字或尾字相同 → 纠正
            String w = NOTE_WORDS[i];
            if (t.length() >= 2 && Math.abs(w.length() - t.length()) <= 1
                    && (w.charAt(0) == t.charAt(0)
                        || w.charAt(w.length() - 1) == t.charAt(t.length() - 1))
                    && littleDiff(t, w)) {
                return w;
            }
        }
        for (int i = 0; i < NOTE_WORDS.length; i++) {   // 「配眼」→ 配眼镜（前缀命中）
            String w = NOTE_WORDS[i];
            if (t.length() >= 2 && w.length() > t.length() && w.startsWith(t)) return w;
        }
        for (int i = 0; i < NOTE_WORDS.length; i++) {   // 词内一字之差（「吾悦超币」→ 吾悦超市）
            String w = NOTE_WORDS[i];
            if (w.length() < 2 || w.length() > t.length()) continue;
            for (int st = 0; st + w.length() <= t.length(); st++) {
                String sub = t.substring(st, st + w.length());
                if (!sub.equals(w) && littleDiff(sub, w)) {
                    return t.substring(0, st) + w + t.substring(st + w.length());
                }
            }
        }
        return t;
    }

    /** 编辑距离 ≤ 1 */
    private boolean littleDiff(String a, String b) {
        int d = Math.abs(a.length() - b.length());
        if (d > 1) return false;
        if (d == 0) {
            int diff = 0;
            for (int i = 0; i < a.length(); i++) if (a.charAt(i) != b.charAt(i)) diff++;
            return diff <= 1;
        }
        String lo = a.length() < b.length() ? a : b;
        String hi = a.length() < b.length() ? b : a;
        int i = 0, j = 0, skip = 0;
        while (i < lo.length() && j < hi.length()) {
            if (lo.charAt(i) == hi.charAt(j)) { i++; j++; }
            else {
                skip++;
                j++;
                if (skip > 1) return false;
            }
        }
        return true;
    }

    /** 繁转简（「吾悅超市」→「吾悦超市」） */
    private String toSimplified(String s) {
        try {
            return android.icu.text.Transliterator.getInstance("Traditional-Simplified")
                    .transliterate(s);
        } catch (Throwable e) {
            return s;
        }
    }

    /** 便签/手写流水：按「支/收」关键词锚点抓条目，日期用 10.5 这类前缀，并用「总支出」反推丢失的小数点 */
    private List<Rec> parseNote(List<BillOCR.Line> lines) {
        List<Rec> out = new ArrayList<Rec>();
        Map<String, List<Rec>> byDay = new HashMap<String, List<Rec>>();
        Map<String, Double> dayTotal = new HashMap<String, Double>();
        List<int[]> seen = new ArrayList<int[]>();
        int curM = -1, curD = -1;

        for (int li = 0; li < lines.size(); li++) {
            BillOCR.Line ln = lines.get(li);
            String s = ln.text == null ? "" : ln.text.trim();
            if (s.length() == 0) continue;

            // 日期只看行首：手写「10.8」常被识别成「108」/「T0.8」，用备用规则兜
            if (s.matches("^[TIl][0-9].*")) s = "1" + s.substring(1);   // T0.8 → 10.8
            java.util.regex.Matcher dm = NOTE_DATE_HEAD.matcher(s);
            boolean gotDate = dm.find();
            if (!gotDate) {
                dm = NOTE_DATE_BARE.matcher(s);
                gotDate = dm.find();
            }
            if (gotDate) {
                int mo = Integer.parseInt(dm.group(1));
                int da = Integer.parseInt(dm.group(2));
                if (mo == 0) mo = curM > 0 ? curM : 10;   // 检测框偶尔把「10.7」的 1 裁掉 → "0.7"
                if (mo >= 1 && mo <= 12 && da >= 1 && da <= 31) {
                    curM = mo;
                    curD = da;
                }
            }
            java.util.regex.Matcher tm = NOTE_TOTAL.matcher(s);
            if (tm.find() && curM > 0) {
                try {
                    double t = Double.parseDouble(tm.group(1));
                    if (t > 0) dayTotal.put(curM + "." + curD, Double.valueOf(t));
                } catch (Exception ignored) { }
            }

            java.util.regex.Matcher em = NOTE_ENTRY.matcher(s);
            int guard = 0;
            while (em.find() && guard++ < 24) {
                String pre = s.substring(0, em.start()).trim();
                if (pre.endsWith("总")) continue;              // 「总支出614.4」是当日合计，不是一条
                double v;
                try {
                    v = Double.parseDouble(em.group(2));
                } catch (Exception e) {
                    continue;
                }
                if (v <= 0 || v > 1000000) continue;
                int cents = (int) Math.round(v * 100);
                boolean dup = false;
                for (int k = 0; k < seen.size(); k++) {
                    int[] sk = seen.get(k);
                    if (sk[0] == cents && Math.abs(sk[1] - ln.cy) < 70) { dup = true; break; }
                }
                if (dup) continue;
                seen.add(new int[]{cents, ln.cy});

                String kw = em.group(1);
                boolean income = kw.startsWith("收") || kw.startsWith("退") || kw.startsWith("转");
                String note = em.group(3) != null ? em.group(3).trim() : "";
                if (note.length() == 0) {
                    String p2 = pre.replaceAll("^[0-9]{1,2}[.,][0-9]{1,2}", "").trim();
                    if (p2.length() > 0 && p2.length() <= 12) note = p2;
                }
                if (note.length() == 0) note = getString(R.string.recog_fallback);
                note = cleanNote(note);
                if (note.length() == 0) note = getString(R.string.recog_fallback);

                Rec r = new Rec();
                r.amount = v;
                r.type = income ? T_INCOME : T_EXPENSE;
                r.note = note;
                r.ts = tsOfDay(curM, curD);
                r.img = "";
                r.cat = guessCat(r.type, r.note);
                out.add(r);
                String key = curM + "." + curD;
                List<Rec> g = byDay.get(key);
                if (g == null) {
                    g = new ArrayList<Rec>();
                    byDay.put(key, g);
                }
                g.add(r);
            }
        }
        fixDayTotals(byDay, dayTotal);

        List<Rec> res = new ArrayList<Rec>();
        for (int i = 0; i < out.size(); i++) {
            Rec r = out.get(i);
            if (r.amount < 0) continue;               // 被判定为「当日合计」的伪条目
            Log.d(PERF, "note " + (r.type == T_INCOME ? "in" : "out") + " " + r.amount + " [" + r.note
                    + "] ts=" + new SimpleDateFormat("MM-dd HH:mm", Locale.CHINA).format(new Date(r.ts)));
            if (!dupExists(r)) res.add(r);
        }
        return res;
    }

    /** 用「总支出X」校正被吃掉小数点的金额：432→43.2、95→9.5、151→15.1（先试 1 个、再试 2 个） */
    private void fixDayTotals(Map<String, List<Rec>> byDay, Map<String, Double> dayTotal) {
        for (Map.Entry<String, Double> e : dayTotal.entrySet()) {
            List<Rec> g = byDay.get(e.getKey());
            if (g == null || g.isEmpty()) continue;
            double target = e.getValue();
            List<Rec> exps = new ArrayList<Rec>();
            double sum = 0;
            for (int i = 0; i < g.size(); i++) {
                if (g.get(i).type == T_EXPENSE) {
                    exps.add(g.get(i));
                    sum += g.get(i).amount;
                }
            }
            if (exps.isEmpty()) continue;
            // 找错：当日合计（总支生X）被当成一条明细 → 去掉它
            if (Math.abs(sum - target) > 0.05) {
                for (int i = 0; i < exps.size(); i++) {
                    Rec a = exps.get(i);
                    if (Math.abs(a.amount - target) <= 0.05) {
                        a.amount = -1;                // 标记删除
                        exps.remove(i);
                        sum -= target;
                        break;
                    }
                }
            }
            if (exps.isEmpty() || Math.abs(sum - target) <= 0.05) continue;
            for (int i = 0; i < exps.size(); i++) {
                Rec a = exps.get(i);
                if (!canShrink(a.amount)) continue;
                double fixed = sum - a.amount + a.amount / 10.0;
                if (Math.abs(fixed - target) <= 0.05) {
                    a.amount = Math.round(a.amount / 10.0 * 100) / 100.0;
                    sum = fixed;
                    break;
                }
            }
            if (Math.abs(sum - target) <= 0.05) continue;
            boolean done = false;
            for (int i = 0; i < exps.size() && !done; i++) {
                Rec a = exps.get(i);
                if (!canShrink(a.amount)) continue;
                for (int j = i + 1; j < exps.size(); j++) {
                    Rec b = exps.get(j);
                    if (!canShrink(b.amount)) continue;
                    double f = sum - a.amount - b.amount + a.amount / 10.0 + b.amount / 10.0;
                    if (Math.abs(f - target) <= 0.05) {
                        a.amount = Math.round(a.amount / 10.0 * 100) / 100.0;
                        b.amount = Math.round(b.amount / 10.0 * 100) / 100.0;
                        sum = f;
                        done = true;
                        break;
                    }
                }
            }
            Log.d(PERF, "day " + e.getKey() + " total=" + target + " parsed=" + sum);
        }
    }

    private boolean canShrink(double v) {
        return v >= 10 && Math.abs(v - Math.round(v)) < 0.001;
    }

    /** 便签日期 10.5 → 当年 10 月 5 日 12:00（月份比当前大就按去年算） */
    private long tsOfDay(int m, int d) {
        Calendar c = Calendar.getInstance();
        if (m <= 0 || d <= 0) return c.getTimeInMillis();
        int yr = c.get(Calendar.YEAR);
        if (m > c.get(Calendar.MONTH) + 1) yr--;
        c.set(yr, m - 1, d, 12, 0, 0);
        c.set(Calendar.MILLISECOND, 0);
        return c.getTimeInMillis();
    }

    /** 两种解析都跑，取条数多的那种（账单截图 vs 便签手写） */
    private List<Rec> parseAny(List<BillOCR.Line> lines) {
        List<Rec> bill = parseBill(lines);
        List<Rec> note = parseNote(lines);
        if (note.size() > bill.size()) {
            Log.d(PERF, "parse=note bill=" + bill.size() + " note=" + note.size());
            return note;
        }
        Log.d(PERF, "parse=bill bill=" + bill.size() + " note=" + note.size());
        return bill;
    }

    /** 账单行解析：按「同一视觉行」把金额和商户/日期配对（ML Kit 按版式分块，行序不可靠） */
    private List<Rec> parseBill(List<BillOCR.Line> lines) {
        List<Rec> out = new ArrayList<Rec>();
        for (int i = 0; i < lines.size(); i++) {
            BillOCR.Line amtLine = lines.get(i);
            Double v0 = amountOf(amtLine.text);
            if (v0 == null || v0 == 0 || Math.abs(v0) > 1000000) continue;
            double v = v0;

            String merchant = null;
            int bestMdy = Integer.MAX_VALUE;
            long ts = -1;
            int bestTdy = Integer.MAX_VALUE;
            StringBuilder row = new StringBuilder();
            StringBuilder near = new StringBuilder();
            for (int k = 0; k < lines.size() && k < lines.size(); k++) {
                if (k == i) continue;
                BillOCR.Line o = lines.get(k);
                int dy = Math.abs(o.cy - amtLine.cy);
                if (dy < 70) {
                    row.append(o.text).append(' ');
                    // 金额左侧的文字才可能是商户
                    if (o.cx < amtLine.cx) {
                        String m = cleanMerchant(o.text);
                        if (m != null && dy < bestMdy) {
                            bestMdy = dy;
                            merchant = m;
                        }
                    }
                } else if (dy < 220) {
                    near.append(o.text).append(' ');
                }
                if (dy < 220) {
                    long t = tsFrom(o.text, -1);
                    if (t > 0 && dy < bestTdy) {
                        bestTdy = dy;
                        ts = t;
                    }
                }
            }
            if (merchant == null) merchant = getString(R.string.recog_fallback);
            if (ts < 0) ts = tsFrom(near.toString(), System.currentTimeMillis());
            boolean income = amtLine.text.trim().startsWith("+")
                    || row.toString().contains("收入") || row.toString().contains("退款")
                    || row.toString().contains("收款") || row.toString().contains("转入")
                    || row.toString().contains("到账");
            double abs = Math.abs(v);

            Rec r = new Rec();
            r.amount = Math.round(abs * 100.0) / 100.0;
            r.type = income ? T_INCOME : T_EXPENSE;
            r.ts = ts;
            r.note = merchant;
            String cn = cleanNote(merchant);
            r.note = cn.length() > 0 ? cn : getString(R.string.recog_fallback);
            r.cat = guessCat(r.type, r.note);
            r.img = "";
            Log.d(PERF, "cand " + (income ? "in" : "out") + " " + r.amount + " [" + r.note + "] ts="
                    + new SimpleDateFormat("MM-dd HH:mm", Locale.CHINA).format(new Date(r.ts)));
            if (!dupExists(r)) out.add(r);
        }
        return out;
    }

    private Double amountOf(String s) {
        String t = s.replace(" ", "").replace("¥", "").replace("￥", "").replace(",", "");
        if (t.length() == 0 || t.length() > 12) return null;
        if (!t.matches("^[-+]?\\d{1,8}(\\.\\d{1,2})?$")) return null;
        try {
            return Double.valueOf(t);
        } catch (Exception e) {
            return null;
        }
    }

    private boolean isDateLine(String s) {
        return s.matches(".*\\d{1,2}\\s*[-/月]\\s*\\d{1,2}.*") || s.matches(".*\\d{1,2}:\\d{2}.*");
    }

    /** 把「商户 3月5日 12:00」里的日期时间去掉，剩下商户名；不像商户名的返回 null */
    private String cleanMerchant(String s) {
        if (s == null) return null;
        String t = s.replaceAll("\\d{1,2}\\s*[-/月]\\s*\\d{1,2}\\s*日?", " ")
                .replaceAll("\\d{1,2}:\\d{2}(:\\d{2})?", " ")
                .replaceAll("[¥￥]", " ")
                .trim();
        if (t.length() == 0) return null;
        if (amountOf(t) != null) return null;
        if (t.matches("^[\\d\\s.:%+\\-,]+$")) return null;
        if (t.contains("账单") || t.contains("明细") || t.contains("微信") || t.contains("支付宝")
                || t.contains("全部交易") || t.contains("筛选")) return null;
        return t.length() > 18 ? t.substring(0, 18) : t;
    }

    /** 从文本里取日期时间；取不到返回 fallback（-1 表示本行没有） */
    private long tsFrom(String ctx, long fallback) {
        Calendar c = Calendar.getInstance();
        boolean any = false;
        java.util.regex.Matcher dm = java.util.regex.Pattern
                .compile("(\\d{1,2})\\s*[-/月]\\s*(\\d{1,2})").matcher(ctx);
        if (dm.find()) {
            int mo = Integer.parseInt(dm.group(1));
            int da = Integer.parseInt(dm.group(2));
            if (mo >= 1 && mo <= 12 && da >= 1 && da <= 31) {
                int yr = c.get(Calendar.YEAR);
                if (mo > c.get(Calendar.MONTH) + 1) yr--;
                c.set(yr, mo - 1, da);
                any = true;
            }
        }
        java.util.regex.Matcher tm = java.util.regex.Pattern
                .compile("(\\d{1,2}):(\\d{2})").matcher(ctx);
        if (tm.find()) {
            int hh = Integer.parseInt(tm.group(1));
            int mi = Integer.parseInt(tm.group(2));
            if (hh < 24 && mi < 60) {
                c.set(Calendar.HOUR_OF_DAY, hh);
                c.set(Calendar.MINUTE, mi);
                any = true;
            }
        }
        if (!any) return fallback;
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        return c.getTimeInMillis();
    }

    private boolean dupExists(Rec r) {
        for (int i = 0; i < recs.size(); i++) {
            Rec o = recs.get(i);
            if (o.type != r.type) continue;
            if (Math.abs(o.amount - r.amount) > 0.001) continue;
            if (Math.abs(o.ts - r.ts) > 60000L) continue;        // 只有「同一分钟内」才可能是重复导入
            String a = o.note == null ? "" : o.note.trim();
            String b = r.note == null ? "" : r.note.trim();
            if (a.length() > 0 && b.length() > 0) {
                if (a.equals(b)) return true;
            } else if (Math.abs(o.ts - r.ts) <= 5000L) {
                return true;      // 备注为空时把窗口收到 5 秒，否则同分钟同金额的真交易会被误吞（审查 2-M6）
            }
        }
        return false;
    }

    /** 识别结果弹层：勾选要导入的记录 */
    /** 长按识别结果 → 改名称/金额（手写识别容易认错字，允许手动修） */
    private void editCand(final Rec r, final TextView nameTv, final TextView amtTv) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(10), dp(20), 0);
        final EditText nameIn = new EditText(this);
        nameIn.setHint(R.string.recog_edit_name);
        nameIn.setText(r.note);
        box.addView(nameIn);
        final EditText amtIn = new EditText(this);
        amtIn.setHint(R.string.recog_edit_amount);
        amtIn.setText(money(r.amount));
        amtIn.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        box.addView(amtIn);
        dialog().setTitle(R.string.recog_edit_title).setView(box)
                .setPositiveButton(R.string.recog_edit_save, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        String nm = nameIn.getText().toString().trim();
                        if (nm.length() > 0) r.note = nm;
                        try {
                            double v = Math.abs(Double.parseDouble(amtIn.getText().toString().trim()));
                            if (v > 0) r.amount = Math.round(v * 100) / 100.0;
                        } catch (Exception ignored) { }
                        r.cat = guessCat(r.type, r.note);
                        nameTv.setText(iconOf(r) + " " + catOf(r) + "  " + r.note);
                        amtTv.setText((r.type == T_INCOME ? "+" : "-") + money(r.amount));
                    }
                })
                .setNegativeButton(R.string.recog_edit_cancel, null)
                .show();
    }

    private void showRecogSheet(final List<Rec> cands) {
        if (dead()) return;
        final boolean[] pick = new boolean[cands.size()];
        for (int i = 0; i < pick.length; i++) pick[i] = true;

        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        final TextView found = tv("", 11.5f, th.muted, false);
        LinearLayout.LayoutParams flp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        flp.bottomMargin = dp(10);
        c.addView(found, flp);

        final List<TextView> circles = new ArrayList<TextView>();
        final Runnable refreshLabel = new Runnable() {
            public void run() {
                int n = 0;
                for (int i = 0; i < pick.length; i++) if (pick[i]) n++;
                found.setText(getString(R.string.recog_found, pick.length, n)
                        + getString(R.string.recog_edit_hint));
            }
        };

        for (int i = 0; i < cands.size(); i++) {
            final int idx = i;
            final Rec r = cands.get(i);
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(12), dp(10), dp(12), dp(10));
            row.setBackground(rounded(th.surface2, 16));
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rlp.bottomMargin = dp(8);
            row.setLayoutParams(rlp);

            TextView pick2 = tv("", 13, th.onPrimary, true);
            pick2.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(dp(24), dp(24));
            plp.rightMargin = dp(10);
            row.addView(pick2, plp);
            circles.add(pick2);

            LinearLayout mid = new LinearLayout(this);
            mid.setOrientation(LinearLayout.VERTICAL);
            final TextView nameTv = tv(iconOf(r) + " " + catOf(r) + "  " + r.note, 12.5f, th.ink, true);
            mid.addView(nameTv);
            mid.addView(tv(dateText(of(r.ts)), 10.5f, th.muted, false));
            row.addView(mid, new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            final TextView amt = tv((r.type == T_INCOME ? "+" : "-") + money(r.amount), 13.5f,
                    r.type == T_INCOME ? th.income : th.ink, true);
            amt.setTypeface(numTf());
            row.addView(amt);

            row.setOnLongClickListener(new View.OnLongClickListener() {
                public boolean onLongClick(View v) {
                    editCand(r, nameTv, amt);
                    return true;
                }
            });

            row.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    pick[idx] = !pick[idx];
                    paintPick(circles.get(idx), pick[idx]);
                    refreshLabel.run();
                }
            });
            c.addView(row);
        }
        for (int i = 0; i < circles.size(); i++) paintPick(circles.get(i), true);
        refreshLabel.run();

        LinearLayout foot = new LinearLayout(this);
        foot.setGravity(Gravity.END);
        TextView allBtn = pillBtn(getString(R.string.select_all), false);
        allBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                boolean anyOff = false;
                for (int i = 0; i < pick.length; i++) if (!pick[i]) anyOff = true;
                for (int i = 0; i < pick.length; i++) pick[i] = anyOff;
                for (int i = 0; i < circles.size(); i++) paintPick(circles.get(i), anyOff);
                refreshLabel.run();
            }
        });
        LinearLayout.LayoutParams alp2 = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        alp2.rightMargin = dp(10);
        allBtn.setLayoutParams(alp2);
        TextView imp = pillBtn(getString(R.string.recog_import), true);
        imp.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                if (!v.isEnabled()) return;
                v.setEnabled(false);                    // 连点两下会重复入账（审查 3-M5）
                Set<String> keys = new HashSet<>();
                for (Rec r : recs) keys.add(keyOf(r));
                final List<Rec> add = new ArrayList<Rec>();
                for (int i = 0; i < pick.length; i++) {
                    if (!pick[i]) continue;
                    Rec r = cands.get(i);
                    if (keys.contains(keyOf(r))) continue;   // 二次去重，与文件导入口径一致
                    keys.add(keyOf(r));
                    add.add(r);
                }
                if (add.isEmpty()) {
                    if (sheetDlg != null) sheetDlg.dismiss();
                    return;
                }
                for (Rec r : add) r.book = curBookId();     // 识别结果入当前账本
                recs.addAll(add);
                needSort = true;
                saveAsync();
                refresh();
                if (sheetDlg != null) sheetDlg.dismiss();
                // 撤销：把这一批整条撤掉（原来传的 null，按钮点了没反应）
                toastUndo(getString(R.string.undo_import_fmt, add.size()), new Runnable() {
                    public void run() {
                        recs.removeAll(add);
                        needSort = true;
                        saveAsync();
                        refresh();
                    }
                });
            }
        });
        foot.addView(allBtn);
        foot.addView(imp);
        sheet(getString(R.string.recog_result), c, foot, false).show();
    }

    // ================= 自定义背景（图片 / 视频）=================

    private SharedPreferences p() {
        return getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    private String bgType() { return p().getString("bg_type", "none"); }

    private String bgName() { return p().getString("bg_file", ""); }

    private int bgDim() { return p().getInt("bg_dim", 34); }

    private File bgDir() {
        File d = new File(getFilesDir(), "bg");
        if (!d.exists()) d.mkdirs();
        return d;
    }

    private void applyBg() {
        if (bgLayer == null) return;
        String type = bgType();
        File f = new File(bgDir(), bgName());
        boolean has = !"none".equals(type) && f.exists();
        bgLayer.setVisibility(has ? View.VISIBLE : View.GONE);
        bgScrim.setBackgroundColor(Drawables.withAlpha(0x000000, bgDim() * 255 / 100));
        if (!has) {
            stopBgVideo();
            bgImage.setImageDrawable(null);
            return;
        }
        if ("video".equals(type)) {
            bgImage.setImageDrawable(null);
            startBgVideo(f);
        } else {
            stopBgVideo();
            Bitmap b = decodeFile(f, 1440);
            bgImage.setImageBitmap(b);
            probeBgBrightness(b);            // 亮背景 → 日期用黑晕；暗背景 → 白晕
            if (heroRoot != null) heroRoot.setBackground(heroBg());
            if (railCur != null) railCur.setBackgroundColor(0x00000000);
            if (railNext != null) railNext.setBackgroundColor(0x00000000);
            styleRailDate(railCurDay, railCurWeek);
            styleRailDate(railNextDay, railNextWeek);
        }
    }

    private Bitmap decodeFile(File f, int maxW) {
        try {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(f.getAbsolutePath(), o);
            int sample = 1;
            while (o.outWidth / sample > maxW) sample *= 2;
            BitmapFactory.Options o2 = new BitmapFactory.Options();
            o2.inSampleSize = sample;
            return BitmapFactory.decodeFile(f.getAbsolutePath(), o2);
        } catch (Exception e) {
            return null;
        }
    }

    private void startBgVideo(File f) {
        try {
            if (bgVideo == null) {
                bgVideo = new VideoView(this);
                bgLayer.addView(bgVideo, 0, new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            }
            bgVideo.setVisibility(View.VISIBLE);
            bgVideo.setVideoPath(f.getAbsolutePath());
            bgVideo.setOnPreparedListener(new MediaPlayer.OnPreparedListener() {
                public void onPrepared(MediaPlayer mp) {
                    mp.setLooping(true);
                    mp.setVolume(0f, 0f);
                }
            });
            bgVideo.start();
        } catch (Exception e) {
            Log.w(PERF, "bg video failed: " + e);
        }
    }

    private void stopBgVideo() {
        if (bgVideo != null) {
            try { bgVideo.stopPlayback(); } catch (Exception ignored) { }
            bgVideo.setVisibility(View.GONE);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (bgVideo != null && "video".equals(bgType())) {
            try { bgVideo.start(); } catch (Exception ignored) { }
        }
    }

    @Override
    protected void onStop() {
        super.onStop();
        // 每天最后一次离开应用时写一份自动备份（一天只写一次，覆盖上一次）
        maybeDailyBackup();
    }

    private void pickBg(boolean video) {
        Intent it = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        it.addCategory(Intent.CATEGORY_OPENABLE);
        it.setType(video ? "video/*" : "image/*");
        try {
            startActivityForResult(it, video ? REQ_BG_VIDEO : REQ_BG_IMAGE);
        } catch (Exception e) {
            Toast.makeText(this, R.string.image_failed, Toast.LENGTH_SHORT).show();
        }
    }

    private void handleBgPick(final Uri uri, final boolean video) {
        Toast.makeText(this, R.string.bg_setting, Toast.LENGTH_SHORT).show();
        IO.execute(new Runnable() {
            public void run() {
                boolean ok = false;
                try {
                    File dir = bgDir();
                    for (File old : dir.listFiles()) old.delete();      // 只保留一个背景
                    File out = new File(dir, video ? "bg.mp4" : "bg.jpg");
                    InputStream in = getContentResolver().openInputStream(uri);
                    FileOutputStream fos = new FileOutputStream(out);
                    long total = 0;
                    try {
                        byte[] buf = new byte[16384];
                        int n;
                        while ((n = in.read(buf)) > 0) {
                            total += n;
                            if (total > 300L * 1024 * 1024) break;
                            fos.write(buf, 0, n);
                        }
                    } finally {
                        try { fos.close(); } catch (Exception ignored) { }
                        try { in.close(); } catch (Exception ignored) { }
                    }
                    p().edit().putString("bg_type", video ? "video" : "image")
                            .putString("bg_file", out.getName()).apply();
                    ok = total > 0;
                } catch (Exception e) {
                    Log.w(PERF, "bg copy failed: " + e);
                }
                final boolean done = ok;
                runOnUiThread(new Runnable() {
                    public void run() {
                        if (dead()) return;
                        if (!done) {
                            Toast.makeText(MainActivity.this, R.string.image_failed,
                                    Toast.LENGTH_SHORT).show();
                            return;
                        }
                        recreate();
                    }
                });
            }
        });
    }

    private void setBgNone() {
        for (File old : bgDir().listFiles()) old.delete();
        p().edit().putString("bg_type", "none").putString("bg_file", "").apply();
        recreate();
    }

    /** 背景设置弹层：图片 / 视频 / 默认 + 遮罩档位 */
    private void showBgSheet() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        final String[] dims = {"0%", "25%", "50%", "70%"};
        final int[] dimv = {0, 25, 50, 70};

        c.addView(groupBox(getString(R.string.bg_title), new View[]{
                sheetRow("\uD83D\uDDBC", th.field, th.ink, getString(R.string.bg_image),
                        "image".equals(bgType()) ? getString(R.string.bg_current) : null,
                        new View.OnClickListener() {
                            public void onClick(View v) {
                                if (sheetDlg != null) sheetDlg.dismiss();
                                pickBg(false);
                            }
                        }),
                sheetRow("\uD83C\uDFA5", th.field, th.ink, getString(R.string.bg_video),
                        "video".equals(bgType()) ? getString(R.string.bg_current) : null,
                        new View.OnClickListener() {
                            public void onClick(View v) {
                                if (sheetDlg != null) sheetDlg.dismiss();
                                pickBg(true);
                            }
                        }),
                sheetRow("\u2B1C", th.field, th.muted, getString(R.string.bg_none),
                        "none".equals(bgType()) ? getString(R.string.bg_current) : null,
                        new View.OnClickListener() {
                            public void onClick(View v) {
                                if (sheetDlg != null) sheetDlg.dismiss();
                                setBgNone();
                            }
                        })
        }));

        final TextView dimSub = tv(bgDim() + "%", 12, th.muted, false);
        LinearLayout dimRow = new LinearLayout(this);
        dimRow.setOrientation(LinearLayout.HORIZONTAL);
        dimRow.setGravity(Gravity.CENTER_VERTICAL);
        dimRow.setPadding(dp(14), dp(13), dp(14), dp(13));
        dimRow.addView(tv(getString(R.string.bg_dim), 13.5f, th.ink, true),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        dimRow.addView(dimSub);
        dimRow.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                int cur = bgDim();
                int next = 0;
                for (int i = 0; i < dimv.length; i++) if (dimv[i] == cur) next = dimv[(i + 1) % dimv.length];
                p().edit().putInt("bg_dim", next).apply();
                dimSub.setText(next + "%");
                if (bgScrim != null) {
                    bgScrim.setBackgroundColor(Drawables.withAlpha(0x000000, next * 255 / 100));
                }
            }
        });
        c.addView(groupBox(null, new View[]{dimRow}));
        sheet(getString(R.string.bg_title), c).show();
    }

    // ================= 卸载前保留一版备份 =================

    /** 直接把 zip 写到系统「下载」目录（MediaStore，不需要存储权限） */
    private Uri makeDownloadsUri(String name) {
        return makeDownloadsUri(name, null);
    }

    private Uri makeDownloadsUri(String name, String relPath) {
        try {
            ContentValues cv = new ContentValues();
            cv.put(MediaStore.Downloads.DISPLAY_NAME, name);
            cv.put(MediaStore.Downloads.MIME_TYPE, "application/zip");
            if (relPath != null && Build.VERSION.SDK_INT >= 29) {
                cv.put(MediaStore.Downloads.RELATIVE_PATH, relPath);
            }
            return getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, cv);
        } catch (Exception e) {
            Log.w(PERF, "downloads uri failed: " + e);
            return null;
        }
    }

    // ================= 每天自动备份到「下载/小账记」（卸载不丢数据）=================

    private boolean autoBkOn() { return p().getBoolean("auto_bk", true); }

    private long autoBkTs() { return p().getLong("auto_bk_ts", 0L); }

    private int autoBkCount() { return p().getInt("auto_bk_count", 0); }

    private String autoBkDay() { return p().getString("auto_bk_day", ""); }

    private static String todayKey() {
        return new SimpleDateFormat("yyyyMMdd", Locale.CHINA).format(new Date());
    }

    /** 自动备份文件名：所有账本一个包，按周打日期（自动备份-2026-10-12.zip） */
    private String autoBkFile(Book b) {
        return "自动备份-" + weekTag() + ".zip";
    }

    /** 本周（周一起算）的日期标签 */
    private static String weekTag() {
        if (WEEK_TEST != null) return WEEK_TEST;        // 仅自测入口（--es bkweek）会设
        Calendar c = Calendar.getInstance();
        c.setFirstDayOfWeek(Calendar.MONDAY);
        c.set(Calendar.DAY_OF_WEEK, Calendar.MONDAY);
        return new SimpleDateFormat("yyyy-MM-dd", Locale.CHINA).format(c.getTime());
    }

    /** 备份只保留最近 4 周 */
    private static final int KEEP_WEEKS = 4;

    /** 备份可能落在的两个目录：新装的写「小账记」，老版本写的在「记账本」里 */
    private static final String BK_DIR_OLD = "记账本";

    /** MediaStore 里的一条自动备份（prune / 复用 URI 都要用它） */
    static class BkRow {
        long id = 0;
        String name = "";
        String rel = "";          // RELATIVE_PATH，API<29 拿不到，留空
        long size = 0;
        String week = "";         // 从文件名里解出来的周标签
    }

    /** RELATIVE_PATH 是否落在我们的备份目录里（新目录 / 老目录都算） */
    private static boolean inBkDir(String relPath) {
        if (relPath == null) return false;
        String rp = relPath.replace('\\', '/');
        if (!rp.startsWith("Download/")) return false;
        return rp.startsWith("Download/" + BK_DIR + "/")
                || rp.startsWith("Download/" + BK_DIR_OLD + "/");
    }

    /** 「自动备份-2026-10-12.zip」→ 2026-10-12；不是我们的文件返回 null。
     *  系统去重的后缀两种都要认：「自动备份-2026-10-26-1.zip」（老代码自己拼的候选名）
     *  和「自动备份-2026-11-02 (2).zip」（MediaStore 自己加的），都算同一周。 */
    private static String weekTagOf(String displayName) {
        if (displayName == null
                || !displayName.startsWith("自动备份-") || !displayName.endsWith(".zip")) return null;
        String s = displayName.substring("自动备份-".length(), displayName.length() - 4);
        if (s.length() < 10) return null;
        if (s.length() > 10) {
            char c = s.charAt(10);
            if (c != '-' && c != ' ') return null;      // 后缀只可能是 -N 或 ' (N)'
        }
        String week = s.substring(0, 10);
        for (int i = 0; i < 10; i++) {
            char ch = week.charAt(i);
            if (i == 4 || i == 7) { if (ch != '-') return null; }
            else if (ch < '0' || ch > '9') return null;
        }
        return week;
    }

    /** 查一遍下载目录里的自动备份条目（scoped storage 下只查得到本次安装自己写的） */
    private List<BkRow> queryBkRows() {
        List<BkRow> out = new ArrayList<BkRow>();
        android.database.Cursor c = null;
        try {
            boolean hasRel = Build.VERSION.SDK_INT >= 29;
            String[] cols = hasRel
                    ? new String[]{MediaStore.Downloads._ID, MediaStore.Downloads.DISPLAY_NAME,
                            MediaStore.Downloads.RELATIVE_PATH, MediaStore.Downloads.SIZE}
                    : new String[]{MediaStore.Downloads._ID, MediaStore.Downloads.DISPLAY_NAME,
                            MediaStore.Downloads.SIZE};
            c = getContentResolver().query(MediaStore.Downloads.EXTERNAL_CONTENT_URI, cols, null, null, null);
            if (c != null) {
                while (c.moveToNext()) {
                    BkRow r = new BkRow();
                    r.id = c.getLong(0);
                    r.name = c.getString(1);
                    if (hasRel) {
                        r.rel = c.getString(2);
                        r.size = c.getLong(3);
                    } else {
                        r.rel = "";
                        r.size = c.getLong(2);
                    }
                    r.week = weekTagOf(r.name);
                    // 老系统拿不到 RELATIVE_PATH，只能按名字认（那边本来就能直接走 File API）
                    boolean dirOk = !hasRel || inBkDir(r.rel);
                    if (r.week != null && dirOk) out.add(r);
                }
            }
        } catch (Exception e) {
            Log.w(PERF, "query auto backups failed: " + e);
        } finally {
            if (c != null) try { c.close(); } catch (Exception ignored) { }
        }
        return out;
    }

    /** 按 URI 读回一条（验证「记住的 URI」还有没有效） */
    private BkRow rowOf(Uri uri) {
        android.database.Cursor c = null;
        try {
            boolean hasRel = Build.VERSION.SDK_INT >= 29;
            String[] cols = hasRel
                    ? new String[]{MediaStore.Downloads._ID, MediaStore.Downloads.DISPLAY_NAME,
                            MediaStore.Downloads.RELATIVE_PATH, MediaStore.Downloads.SIZE}
                    : new String[]{MediaStore.Downloads._ID, MediaStore.Downloads.DISPLAY_NAME,
                            MediaStore.Downloads.SIZE};
            c = getContentResolver().query(uri, cols, null, null, null);
            if (c != null && c.moveToFirst()) {
                BkRow r = new BkRow();
                r.id = c.getLong(0);
                r.name = c.getString(1);
                if (hasRel) {
                    r.rel = c.getString(2);
                    r.size = c.getLong(3);
                } else {
                    r.rel = "";
                    r.size = c.getLong(2);
                }
                r.week = weekTagOf(r.name);
                return r;
            }
        } catch (Exception e) {
            Log.w(PERF, "read backup row failed: " + e);
        } finally {
            if (c != null) try { c.close(); } catch (Exception ignored) { }
        }
        return null;
    }

    /** 在下载目录里按「周标签」找同一周那份（优先「小账记」里正式名那份，其次体积最大的） */
    private BkRow findRow(String week) {
        BkRow best = null;
        for (BkRow r : queryBkRows()) {
            if (!week.equals(r.week)) continue;
            if (best == null) { best = r; continue; }
            if (rankOf(r) > rankOf(best)) best = r;
        }
        return best;
    }

    /** 同一周的多个条目里，谁更值得留：小账记 > 老目录，正式名 > 变体，体积大有数据的 > 0 字节 */
    private int rankOf(BkRow r) {
        int v = 0;
        if (r.rel != null && r.rel.startsWith("Download/" + BK_DIR + "/")) v += 4;
        if (r.name.equals("自动备份-" + r.week + ".zip")) v += 2;
        if (r.size > 0) v += 1;
        return v;
    }

    /** 名字被系统改成「… (2).zip」时，把正式名抢回来；每周只试一次，抢不回来就保持现状（不反复改名） */
    private void normalizeBkName(Uri uri, String want, String week) {
        String flag = "auto_bk_renamed_" + week;
        if (p().getBoolean(flag, false)) return;
        try {
            String real = displayNameOf(uri);
            if (real == null || real.equals(want)) return;
            ContentValues cv = new ContentValues();
            cv.put(MediaStore.Downloads.DISPLAY_NAME, want);
            getContentResolver().update(uri, cv, null, null);
            String after = displayNameOf(uri);
            if (want.equals(after)) Log.d(PERF, "auto backup name restored: " + real + " -> " + want);
            else Log.d(PERF, "auto backup keeps system name: " + after);
        } catch (Exception e) {
            Log.w(PERF, "normalize backup name failed: " + e);
        }
        p().edit().putBoolean(flag, true).apply();
    }

    /** 删掉本周多出来的副本（-1/-2 变体、0 字节残留），正式那份不动 */
    private int cleanStaleWeekCopies(String canonicalName) {
        int n = 0;
        String wk = weekTagOf(canonicalName);
        if (wk == null) return 0;
        List<BkRow> rows = queryBkRows();
        for (BkRow r : rows) {
            if (!wk.equals(r.week)) continue;
            if (canonicalName.equals(r.name) && r.size > 0) continue;   // 正式那份留着
            n += deleteRowById(r.id, r.name);
        }
        if (n > 0) Log.d(PERF, "clean stale copies of " + canonicalName + " -> " + n);
        return n;
    }

    /** 删一条备份：先走 MediaStore；系统不给删（别的安装写的）再试文件路径直删 */
    private int deleteRowById(long id, String name) {
        try {
            int n = getContentResolver().delete(android.content.ContentUris.withAppendedId(
                    MediaStore.Downloads.EXTERNAL_CONTENT_URI, id), null, null);
            if (n > 0) {
                Log.d(PERF, "delete old backup " + name + " -> " + n);
            } else if (deleteByFilePath(name)) {
                Log.d(PERF, "delete old backup " + name + " -> 1（走文件路径）");
                n = 1;
            } else {
                Log.w(PERF, "delete old backup " + name + " -> 0（系统没删，可能是别的安装留下的文件）");
            }
            return n;
        } catch (Exception e) {
            Log.w(PERF, "delete old backup " + name + " failed: " + e);
            return deleteByFilePath(name) ? 1 : 0;
        }
    }

    /** 兜底：直接按 /sdcard/Download/… 删（目录还归本次安装所有时有效；无权时返回 false） */
    private boolean deleteByFilePath(String name) {
        try {
            File dir = android.os.Environment.getExternalStoragePublicDirectory(
                    android.os.Environment.DIRECTORY_DOWNLOADS);
            String[] subs = {BK_DIR, BK_DIR_OLD};
            for (String sub : subs) {
                File f = new File(new File(dir, sub), name);
                if (!f.exists()) continue;
                if (f.delete()) {
                    String path = f.getAbsolutePath();
                    try {
                        android.media.MediaScannerConnection.scanFile(this, new String[]{path}, null, null);
                    } catch (Exception e) {
                        Log.w(PERF, "rescan backup failed: " + path + " " + e);
                    }
                    return true;
                }
                Log.w(PERF, "backup file not deletable: " + f.getAbsolutePath());
            }
        } catch (Exception e) {
            Log.w(PERF, "delete backup by path failed: " + name + " " + e);
        }
        return false;
    }

    /**
     * 只留最近 4 周（一个月历史），更老的删掉。
     * 按「周标签」而不是文件名排序；同周只留一份正式的（变体、0 字节残留一并清掉）。
     * 注意：scoped storage 下 query 只看得到本次安装自己写的条目，别的安装留下的老文件删不掉，
     * 所以这里把「看得见几条 / 删了几条」都打日志，避免再出现静默什么都不做的情况。
     */
    private void pruneBackups(Uri keepUri) {
        List<BkRow> rows = queryBkRows();
        if (rows.isEmpty()) {
            Log.d(PERF, "prune backups rows=0（当前安装名下没有可管理的备份）");
            return;
        }
        long keepId = -1;
        if (keepUri != null) {
            try { keepId = android.content.ContentUris.parseId(keepUri); } catch (Exception ignored) { }
        }
        // yyyy-MM-dd 可以直接字符串比大小
        List<String> weeks = new ArrayList<String>();
        for (BkRow r : rows) if (!weeks.contains(r.week)) weeks.add(r.week);
        Collections.sort(weeks);
        Set<String> keepWeeks = new HashSet<String>();
        for (int i = Math.max(0, weeks.size() - KEEP_WEEKS); i < weeks.size(); i++) keepWeeks.add(weeks.get(i));
        // 每个保留周选一个「守门」条目：本次刚写的那份 > 小账记里正式名那份 > 体积最大的
        Map<String, Long> keeper = new HashMap<String, Long>();
        Map<String, Integer> bestRank = new HashMap<String, Integer>();
        for (BkRow r : rows) {
            if (!keepWeeks.contains(r.week)) continue;
            int rank = rankOf(r) + (r.id == keepId ? 100 : 0);
            Integer cur = bestRank.get(r.week);
            if (cur == null || rank > cur) {
                bestRank.put(r.week, rank);
                keeper.put(r.week, r.id);
            }
        }
        int del = 0;
        for (BkRow r : rows) {
            if (!keepWeeks.contains(r.week)) {                 // 太老的一整周
                del += deleteRowById(r.id, r.name);
            } else if (!Long.valueOf(r.id).equals(keeper.get(r.week))) {   // 同周的变体 / 重复 / 0 字节
                del += deleteRowById(r.id, r.name);
            }
        }
        Log.d(PERF, "prune backups rows=" + rows.size() + " weeks=" + weeks.size()
                + " keep=" + keepWeeks.size() + " del=" + del + " keepUri=" + keepUri);
    }

    private String autoBkSub() {
        if (!autoBkOn()) return getString(R.string.auto_bk_off);
        String path = getString(R.string.auto_bk_path_fmt, autoBkFile(curBook()));
        long ts = autoBkTs();
        if (ts <= 0) {
            return getString(R.string.auto_bk_none) + "\n" + path;
        }
        return getString(R.string.auto_bk_last_fmt,
                new SimpleDateFormat("MM-dd HH:mm", Locale.CHINA).format(new Date(ts)), autoBkCount())
                + "\n" + path;
    }

    private void toggleAutoBk() {
        boolean on = !autoBkOn();
        p().edit().putBoolean("auto_bk", on).apply();
        if (on) maybeDailyBackup();                 // 打开就顺手补一版
        if (sheetDlg != null) sheetDlg.dismiss();
        showThemePicker();                          // 重开弹层，副标题要跟着变
    }

    /** 当天最后一次离开应用时：每个账本各写一份（一天一次，互不影响） */
    private void maybeDailyBackup() {
        try {
            if (!autoBkOn() || recs.isEmpty()) return;
            if (weekTag().equals(autoBkDay())) return;                // 这周写过了
            final List<Rec> snap = new ArrayList<Rec>(recs);            // 全部账本一个包
            final Book cb = curBook();
            p().edit().putString("auto_bk_day", weekTag()).apply();     // 先占位
            IO.execute(new Runnable() {
                public void run() {
                    if (writeAutoBackup(cb, snap)) {
                        p().edit().putLong("auto_bk_ts", System.currentTimeMillis())
                                .putInt("auto_bk_count", snap.size()).apply();
                    } else {
                        p().edit().remove("auto_bk_day").apply();       // 失败下次再试
                    }
                }
            });
        } catch (Exception e) {
            Log.w(PERF, "daily backup failed: " + e);
        }
    }

    /** 手动补一次：写全部账本那一个包（覆盖） */
    private void backupNow() {
        final Book cb = curBook();
        final List<Rec> snap = new ArrayList<Rec>(recs);
        if (snap.isEmpty()) {
            Toast.makeText(this, getString(R.string.auto_bk_fail), Toast.LENGTH_SHORT).show();
            return;
        }
        if (!autoBkOn()) p().edit().putBoolean("auto_bk", true).apply();
        final int n = snap.size();
        Toast.makeText(this, getString(R.string.auto_bk_now) + "…", Toast.LENGTH_SHORT).show();
        IO.execute(new Runnable() {
            public void run() {
                final boolean ok = writeAutoBackup(cb, snap);
                if (ok) {
                    p().edit().putString("auto_bk_day", weekTag())
                            .putLong("auto_bk_ts", System.currentTimeMillis())
                            .putInt("auto_bk_count", n).apply();
                }
                runOnUiThread(new Runnable() {
                    public void run() {
                        if (dead()) return;
                        Toast.makeText(MainActivity.this,
                                ok ? getString(R.string.auto_bk_done_fmt, n)
                                   : getString(R.string.auto_bk_fail),
                                Toast.LENGTH_LONG).show();
                    }
                });
            }
        });
    }

    /**
     * 写一份自动备份。同一周只对应一个文件：能复用就原地覆盖（文件 id 稳定，不产生 -1/-2 副本），
     * 只有真的找不到才新建。顺序：① 记住的 URI（先验证）→ ② 按名字+目录在 MediaStore 里找回 → ③ 新建。
     */
    private boolean writeAutoBackup(Book b, List<Rec> snap) {
        try {
            String name = autoBkFile(b);
            String relPath = "Download/" + BK_DIR + "/";
            String week = weekTag();
            String key = "auto_bk_uri_" + week;
            OutputStream os = null;
            Uri uri = null;

            // ① 上次记住的那份：还能读到、是同一周、目录也对得上 → 原地覆盖
            String saved = p().getString(key, "");
            if (saved.length() > 0) {
                Uri old = Uri.parse(saved);
                BkRow row = rowOf(old);
                // 只要求「同一周 + 在我们目录里」：系统去重改名后（…(2).zip）名字不等也算有效，
                // 否则每次都会判定失效→重新 insert，副本就会无限长
                boolean ok = row != null && week.equals(row.week)
                        && (row.rel == null || row.rel.length() == 0 || inBkDir(row.rel));
                if (ok) {
                    try {
                        os = getContentResolver().openOutputStream(old, "rwt");   // rwt = 截断重写
                        uri = old;
                        normalizeBkName(old, name, week);
                    } catch (Exception e) {
                        Log.w(PERF, "reopen old auto backup failed: " + e);
                        os = null;
                        uri = null;
                    }
                } else {
                    Log.d(PERF, "saved auto backup uri stale: " + saved);
                }
            }

            // ② 没记住 / 已失效：在 MediaStore 里按「周标签 + 目录」找回同一周那份，直接复用它的 URI
            if (os == null) {
                BkRow found = findRow(week);
                if (found != null) {
                    Uri u = android.content.ContentUris.withAppendedId(
                            MediaStore.Downloads.EXTERNAL_CONTENT_URI, found.id);
                    try {
                        os = getContentResolver().openOutputStream(u, "rwt");
                        uri = u;
                        normalizeBkName(u, name, week);
                        Log.d(PERF, "reuse auto backup id=" + found.id + " name=" + found.name);
                    } catch (Exception e) {
                        Log.w(PERF, "reuse auto backup failed: " + e);
                        os = null;
                        uri = null;
                    }
                }
            }

            // ③ 确实没有（第一次写 / 被用户删了）：清掉本周残留副本，再新建
            if (os == null) {
                cleanStaleWeekCopies(name);
                Uri u = makeDownloadsUri(name, relPath);       // RELATIVE_PATH 必须以 / 结尾
                if (u == null) return false;
                try {
                    os = getContentResolver().openOutputStream(u);
                } catch (Exception e) {
                    Log.w(PERF, "create auto backup failed: " + e);
                }
                if (os == null) {
                    try { getContentResolver().delete(u, null, null); } catch (Exception e) {
                        Log.w(PERF, "drop bad auto backup row failed: " + e);
                    }
                    return false;
                }
                String real = displayNameOf(u);
                if (real != null && !real.equals(name)) {
                    // 系统因为同名条目改了名：把真实条目记住，下次原地覆盖，副本不再继续长
                    Log.w(PERF, "auto backup renamed by system: " + real);
                }
                uri = u;
            }

            p().edit().putString(key, uri.toString()).apply();   // 记住这份，下周同一周内都原地覆盖
            try {
                bkForFile = null;                   // 一个包里装全部账本
                writeBackup(os, snap);
                pruneBackups(uri);                  // 只留最近 4 周
            } finally {
                bkForFile = null;
                try { os.close(); } catch (Exception ignored) { }
            }
            return true;
        } catch (Exception e) {
            Log.w(PERF, "auto backup write failed: " + e);
            return false;
        }
    }


    /** 插入后 MediaStore 可能自动改名，读回真实文件名 */
    private String displayNameOf(Uri uri) {
        android.database.Cursor c = null;
        try {
            c = getContentResolver().query(uri,
                    new String[]{MediaStore.Downloads.DISPLAY_NAME}, null, null, null);
            if (c != null && c.moveToFirst()) return c.getString(0);
        } catch (Exception ignored) {
        } finally {
            if (c != null) try { c.close(); } catch (Exception ignored) { }
        }
        return null;
    }

    /** 空账本时：看看手机里有没有上一版留下的自动备份，有就问要不要读回来 */
    private void maybeOfferRestore() {
        try {
            if (!recs.isEmpty() || !autoBkOn()) return;
            // 自测跑批（--es bill/recog）时不弹恢复提示，免得挡住导入流程
            if (getIntent() != null
                    && (getIntent().hasExtra("bill") || getIntent().hasExtra("recog"))) return;
            IO.execute(new Runnable() {
                public void run() {
                    final Backup bk = readAutoBackup();
                    runOnUiThread(new Runnable() {
                        public void run() {
                            if (!dead()) showRestoreDialog(bk);
                        }
                    });
                }
            });
        } catch (Exception e) {
            Log.w(PERF, "offer restore failed: " + e);
        }
    }

    /** 读当前账本那一份「下载/小账记/自动备份-<账本>.zip」 */
    private Backup readAutoBackup() {
        try {
            String name = autoBkFile(curBook());
            BkRow row = findRow(weekTagOf(name));    // 同一周那份：优先「下载/小账记」，其次老的「下载/记账本」
            if (row == null) return null;
            Uri uri = android.content.ContentUris.withAppendedId(
                    MediaStore.Downloads.EXTERNAL_CONTENT_URI, row.id);
            byte[] data = readAll(uri);
            return readBackup(data);
        } catch (Exception e) {
            Log.w(PERF, "read auto backup failed: " + e);
            return null;
        }
    }

    private void showRestoreDialog(final Backup bk) {
        if (dead()) return;
        if (bk != null && bk.recs != null && !bk.recs.isEmpty()) {
            String when = autoBkTs() > 0
                    ? new SimpleDateFormat("MM-dd HH:mm", Locale.CHINA).format(new Date(autoBkTs()))
                    : getString(R.string.auto_bk_none);
            String msg = getString(R.string.restore_desc) + "\n\n"
                    + getString(R.string.restore_found_fmt, when, bk.recs.size(), bk.imgs.size());
            Dialog d = alert("\uD83D\uDCE5", getString(R.string.restore_title), msg,
                    getString(R.string.restore_now), getString(R.string.restore_later),
                    new View.OnClickListener() {
                        public void onClick(View v) { applyRestore(bk, true); }
                    });
            if (d != null) d.show();
        } else {
            // 读不到（多数是重装后新 UID 无权）：不自动弹窗打扰，
            // 用户可在「备份」页点「从「下载」找回自动备份」自己挑那个 zip
            Log.d(PERF, "auto backup not readable, skip restore prompt");
        }
    }

    private void pickBackupFile() {
        try {
            Intent it = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            it.addCategory(Intent.CATEGORY_OPENABLE);
            it.setType("*/*");
            startActivityForResult(it, REQ_IMPORT);   // 复用导入通道（zip → readBackup → askRestore）
        } catch (Exception e) {
            Log.w(PERF, "pick backup failed: " + e);
        }
    }


    static class Slot {
        int type;
        Rec rec;
        Calendar cal;
        double exp, inc;
        int count;
    }

    static class RowHolder {
        TextView icon, name, note, amount, time, no, pick;
        ImageView thumb;
        Rec rec;
    }

    static class HeadHolder {
        View bar;
        TextView day, sum, cnt;
    }

    static class Rec {
        double amount;
        int type;
        int cat;
        String note;
        String img;
        long ts;
        String book = "0";      // 所属账本 id
    }

    static class Book {
        String id;
        String name;
        String icon;      // emoji；"@b<id>.jpg" 表示用户自己上传的图

        String iconText() {
            return icon == null || icon.length() == 0 ? "\uD83D\uDCDA" : icon;
        }

        boolean customImg() { return icon != null && icon.startsWith("@"); }
    }
}
