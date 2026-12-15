package com.jizhang.app;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.util.Log;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/**
 * 长截图 OCR：把超长图片按横条切片分别识别，再按整图坐标合并。
 * 识别内核 = {@link PpOcr}（PP-OCR + ONNX Runtime，离线，无需联网/密钥）。
 * 每条带 bounding box —— 账单是「左边商户 / 右边金额」的两列版式，
 * 检测模型会先输出整块左列再输出金额块，所以必须靠坐标而不是行序去配对。
 */
public class BillOCR {

    public static class Line {
        public String text;
        public int cx, cy, x0, y0, x1, y1;
    }

    public interface Callback {
        void done(List<Line> lines, String err);
    }

    private static final int BAND = 1400;
    private static final int OVERLAP = 160;
    private static final int MAX_W = 1400;       // 整图解码上限（过大 ARGB 位图会 OOM，审查 1-S3）
    private static final int MAX_H = 8000;

    private static final java.util.concurrent.atomic.AtomicBoolean RUNNING =
            new java.util.concurrent.atomic.AtomicBoolean(false);

    public void run(final File file, final Callback cb) {
        if (!RUNNING.compareAndSet(false, true)) return;   // 连点两次不让两轮推理并行（审查 1-M9）
        new Thread(new Runnable() {
            public void run() {
                List<Line> out = new ArrayList<Line>();
                String err = null;
                Bitmap full = null;
                try {
                    full = decode(file);
                    if (full == null) {
                        err = "decode failed";
                        try { cb.done(out, err); } catch (Throwable t) {
                            Log.w("JZPERF", "ocr callback failed: " + t);
                        } finally {
                            RUNNING.set(false);
                        }
                        return;
                    }
                    int step = BAND - OVERLAP;
                    int y = 0;
                    int guard = 0;
                    while (y < full.getHeight() && guard++ < 60) {
                        int bh = Math.min(BAND, full.getHeight() - y);
                        boolean more = (y + bh < full.getHeight());
                        Bitmap tile = Bitmap.createBitmap(full, 0, y, full.getWidth(), bh);
                        List<Line> part = recognize(tile, y, y > 0, more);
                        tile.recycle();
                        merge(out, part);
                        if (!more) break;
                        y += step;
                    }
                    Collections.sort(out, new Comparator<Line>() {
                        public int compare(Line a, Line b) {
                            if (a.cy != b.cy) return a.cy - b.cy;
                            return a.cx - b.cx;
                        }
                    });
                } catch (Throwable t) {
                    err = t.getClass().getSimpleName() + ":" + t.getMessage();
                    Log.w("JZPERF", "bill-ocr band failed", t);
                } finally {
                    if (full != null) full.recycle();
                }
                try {
                    cb.done(out, err);        // 回调里的异常不能把子线程炸掉（会杀进程）
                } catch (Throwable t) {
                    Log.w("JZPERF", "ocr callback failed: " + t);
                } finally {
                    RUNNING.set(false);
                }
            }
        }, "bill-ocr").start();
    }

    /** 合并切片结果：重叠带里同一条会被识别两次 —— 同视觉行 + （文字相同 或 横向基本重合）才判重。
     *  只看文字会漏去重（识别差一个字就重复入账），只看位置又会把同一行左右两栏误并（审查 1-M8）。 */
    private void merge(List<Line> out, List<Line> part) {
        for (int i = 0; i < part.size(); i++) {
            Line a = part.get(i);
            boolean dup = false;
            for (int k = 0; k < out.size(); k++) {
                Line b = out.get(k);
                int ov = Math.min(a.y1, b.y1) - Math.max(a.y0, b.y0);
                int hmin = Math.min(a.y1 - a.y0, b.y1 - b.y0);
                int hx = Math.min(a.x1, b.x1) - Math.max(a.x0, b.x0);
                int wmin = Math.min(a.x1 - a.x0, b.x1 - b.x0);
                boolean sameRow = hmin > 0 && ov * 2 > hmin;
                boolean sameWord = b.text.replace(" ", "").equals(a.text.replace(" ", ""));
                // 横向重合 + 文本长度几乎一致才算同一条；否则会把同一行左右两栏的不同文字并掉（丢数据）
                boolean sameSpan = wmin > 0 && hx * 2 > wmin
                        && Math.abs(a.text.length() - b.text.length()) <= 1;
                if (sameRow && (sameWord || sameSpan)) {
                    dup = true;
                    break;
                }
            }
            if (!dup) out.add(a);
        }
    }

    private Bitmap decode(File f) {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(f.getAbsolutePath(), o);
        int w = o.outWidth, h = o.outHeight;
        if (w <= 0 || h <= 0) return null;
        int sample = 1;
        while (w / sample > MAX_W || h / sample > MAX_H) sample *= 2;
        if (sample > 8) sample = 8;
        BitmapFactory.Options o2 = new BitmapFactory.Options();
        o2.inSampleSize = sample;
        // OCR 只需要灰度信息：超大图用 RGB_565 省一半内存（阈值放高，避免影响小图识别精度）
        o2.inPreferredConfig = ((long) w * h / sample / sample > 8_000_000L)
                ? Bitmap.Config.RGB_565 : Bitmap.Config.ARGB_8888;
        return BitmapFactory.decodeFile(f.getAbsolutePath(), o2);
    }

    private List<Line> recognize(Bitmap b, final int offsetY, boolean skipTop, boolean skipBottom) {
        return PpOcr.recognize(b, offsetY, skipTop, skipBottom);
    }
}
