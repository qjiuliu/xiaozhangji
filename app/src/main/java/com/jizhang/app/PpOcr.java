package com.jizhang.app;

import android.content.Context;
import android.graphics.Bitmap;
import android.util.Log;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.nio.FloatBuffer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import ai.onnxruntime.OnnxTensor;
import ai.onnxruntime.OrtEnvironment;
import ai.onnxruntime.OrtSession;

/**
 * PP-OCR（ONNX Runtime）离线识别引擎：DB 检测文本框 → 逐行 CRNN 识别 → CTC 解码。
 * 相比 ML Kit（印刷体语料训练）对手写便签友好得多；模型随包内置，不联网、不需要 key。
 *
 * 模型：pp_det.onnx(9.9MB, PP-OCRv6 det small) + pp_rec.onnx(4.5MB, PP-OCRv6 rec tiny)
 * 字表：pp_keys.txt（从 rec 模型元数据里抽出来的 6904 字）
 */
public class PpOcr {

    private static final String TAG = "JZPERF";
    private static final int DET_LIMIT = 960;      // 检测输入的最大边
    private static final float DET_TH = 0.3f;      // 概率图阈值
    private static final int REC_H = 48;           // rec 输入高度（PP-OCR 固定）
    private static final int REC_MAXW = 1280;      // 单次 rec 的最大宽度，超长行切段

    private static volatile OrtEnvironment env;
    private static volatile OrtSession detSess;
    private static volatile OrtSession recSess;
    private static volatile String[] chars;
    private static volatile boolean inited = false;
    private static volatile String initErr = null;
    private static volatile long lastTry = 0;
    private static volatile boolean keysWarned = false;

    public static synchronized boolean init(Context ctx) {
        if (inited && initErr == null) return true;
        if (initErr != null && System.currentTimeMillis() - lastTry < 30000) return false;  // 失败后 30s 内不重试
        lastTry = System.currentTimeMillis();
        long t0 = System.currentTimeMillis();
        try {
            env = OrtEnvironment.getEnvironment();
            OrtSession.SessionOptions o = new OrtSession.SessionOptions();
            o.setIntraOpNumThreads(Math.max(1, Runtime.getRuntime().availableProcessors() / 2));
            detSess = env.createSession(asset(ctx, "pp_det.onnx").getAbsolutePath(), o);
            recSess = env.createSession(asset(ctx, "pp_rec.onnx").getAbsolutePath(), o);
            chars = loadKeys(ctx);
            inited = true;                       // 只有真正成功才置位（否则首启失败后永不恢复）
            initErr = null;
            Log.d(TAG, "ppocr init ok " + (System.currentTimeMillis() - t0) + "ms chars=" + chars.length);
        } catch (Throwable t) {
            initErr = String.valueOf(t);
            inited = true;
            try { if (detSess != null) { detSess.close(); detSess = null; } } catch (Throwable ignored) { }
            try { if (recSess != null) { recSess.close(); recSess = null; } } catch (Throwable ignored) { }
            Log.w(TAG, "ppocr init failed: " + t);
        }
        return initErr == null;
    }

    public static String error() {
        return initErr;
    }

    /** 把 assets 里的模型复制到私有目录（ORT 只能从文件加载），已存在且大小一致就跳过 */
    private static File asset(Context ctx, String name) throws Exception {
        File dir = new File(ctx.getFilesDir(), "ocr");
        if (!dir.exists()) dir.mkdirs();
        File f = new File(dir, name);
        long want = -1;
        try {
            InputStream probe = ctx.getAssets().open(name);
            want = 0;
            byte[] buf = new byte[65536];
            int n;
            while ((n = probe.read(buf)) > 0) want += n;
            probe.close();
        } catch (Throwable ignored) { }
        if (f.exists() && f.length() == want && f.length() > 0) return f;
        File tmp = new File(dir, name + ".tmp");
        if (tmp.exists()) tmp.delete();
        InputStream in = ctx.getAssets().open(name);
        FileOutputStream fo = new FileOutputStream(tmp);      // 先写临时名再 rename：中途被杀不会留半截模型
        try {
            byte[] buf = new byte[65536];
            int n;
            while ((n = in.read(buf)) > 0) fo.write(buf, 0, n);
            fo.flush();
        } finally {
            try { fo.close(); } catch (Exception ignored) { }
            try { in.close(); } catch (Exception ignored) { }
        }
        if (f.exists()) f.delete();
        return tmp.renameTo(f) ? f : tmp;
    }

    private static String[] loadKeys(Context ctx) throws Exception {
        InputStream in = ctx.getAssets().open("pp_keys.txt");
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
        in.close();
        String s = bo.toString("UTF-8");
        String[] a = s.split("\n", -1);
        for (int i = 0; i < a.length; i++) a[i] = a[i].replace("\r", "");
        if (a.length < 2) throw new IllegalStateException("bad keys file");
        return a;
    }

    /** 识别一块位图（返回坐标需加上 offsetY 还原到整图）
     *  skipTopEdge/skipBottomEdge：贴条带上下边的行会被裁掉半个字，交给相邻条带认（条带间有 160px 重叠） */
    public static List<BillOCR.Line> recognize(final Bitmap bmp, final int offsetY,
                                               final boolean skipTopEdge,
                                               final boolean skipBottomEdge) {
        List<BillOCR.Line> out = new ArrayList<BillOCR.Line>();
        if (bmp == null || !inited || initErr != null || detSess == null || recSess == null
                || chars == null) {
            return out;                       // init 未完成/失败时别硬跑（否则 NPE 被吞，表现为「没识别到」）
        }
        long t0 = System.currentTimeMillis();
        try {
            List<int[]> boxes = detect(bmp);
            int ok = 0, edge = 40;
            for (int i = 0; i < boxes.size(); i++) {
                int[] b = boxes.get(i);
                if (skipTopEdge && b[1] < edge) continue;
                if (skipBottomEdge && b[3] > bmp.getHeight() - edge) continue;
                String txt = recLine(bmp, b);
                if (txt == null || txt.trim().length() == 0) continue;
                BillOCR.Line l = new BillOCR.Line();
                l.text = txt;
                l.x0 = b[0];
                l.y0 = offsetY + b[1];
                l.x1 = b[2];
                l.y1 = offsetY + b[3];
                l.cx = (b[0] + b[2]) / 2;
                l.cy = offsetY + (b[1] + b[3]) / 2;
                out.add(l);
                ok++;
            }
            Log.d(TAG, "ppocr boxes=" + boxes.size() + " lines=" + ok + " "
                    + (System.currentTimeMillis() - t0) + "ms " + bmp.getWidth() + "x" + bmp.getHeight());
        } catch (Throwable t) {
            Log.w(TAG, "ppocr recognize failed: " + t);
        }
        return out;
    }

    // ---------- 1) 检测：DB 概率图 → 连通域 → 合并成行 ----------

    private static List<int[]> detect(Bitmap src) throws Exception {
        int w0 = src.getWidth(), h0 = src.getHeight();
        float scale = DET_LIMIT / (float) Math.max(w0, h0);
        if (scale > 2f) scale = 2f;
        int w = Math.max(32, Math.round(w0 * scale));
        int h = Math.max(32, Math.round(h0 * scale));
        w = (w + 31) / 32 * 32;
        h = (h + 31) / 32 * 32;

        Bitmap sm = Bitmap.createScaledBitmap(src, w, h, true);
        int[] px = new int[w * h];
        sm.getPixels(px, 0, w, 0, 0, w, h);
        if (sm != src) sm.recycle();      // 尺寸相同时 createScaledBitmap 返回源对象本身，别误回收

        final float[] mean = {0.485f, 0.456f, 0.406f};
        final float[] std = {0.229f, 0.224f, 0.225f};
        float[] in = new float[3 * w * h];
        for (int i = 0; i < w * h; i++) {
            int p = px[i];
            in[i] = (((p >> 16) & 255) / 255f - mean[0]) / std[0];
            in[w * h + i] = (((p >> 8) & 255) / 255f - mean[1]) / std[1];
            in[2 * w * h + i] = ((p & 255) / 255f - mean[2]) / std[2];
        }

        float[] map;
        OnnxTensor t = OnnxTensor.createTensor(env, FloatBuffer.wrap(in), new long[]{1, 3, h, w});
        try {
            Map<String, OnnxTensor> feed = new HashMap<String, OnnxTensor>();
            feed.put("x", t);
            OrtSession.Result r = detSess.run(feed);
            try {
                OnnxTensor ot = (OnnxTensor) r.get(0);
                long[] dshp = ot.getInfo().getShape();
                FloatBuffer fb = ot.getFloatBuffer();
                map = new float[fb.remaining()];
                fb.get(map);
                if (dshp.length == 4 && dshp[2] * dshp[3] != (long) w * h) {
                    Log.w(TAG, "det output " + dshp[2] + "x" + dshp[3] + " != input " + h + "x" + w);
                }
            } finally {
                r.close();
            }
        } finally {
            t.close();
        }

        boolean[] bin = new boolean[w * h];
        int mw = Math.min(w, 1 + (int) Math.round(Math.sqrt(map.length / (double) (h > 0 ? h : 1))));
        if (mw <= 0) mw = w;
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int idx = y * w + x;
                if (idx < map.length) bin[idx] = map[idx] > DET_TH;
            }
        }

        List<int[]> comps = components(bin, w, h);
        List<int[]> lines = mergeLines(comps);
        // 还原到原图坐标并外扩一点（DB 输出是收缩后的区域）
        List<int[]> out = new ArrayList<int[]>();
        float inv = 1f / scale;
        for (int i = 0; i < lines.size(); i++) {
            int[] b = lines.get(i);
            int bh = b[3] - b[1];
            // 横向多留（框偏紧会把「95」的 9 裁掉）；纵向只能小留，否则会吃进上下行的字
            int padY = Math.max(3, Math.round(bh * 0.22f));
            int padX = Math.max(6, Math.round(bh * 0.6f));
            int x0 = Math.max(0, Math.round((b[0] - padX) * inv));
            int y0 = Math.max(0, Math.round((b[1] - padY) * inv));
            int x1 = Math.min(w0, Math.round((b[2] + padX) * inv));
            int y1 = Math.min(h0, Math.round((b[3] + padY) * inv));
            if (x1 - x0 < 3 || y1 - y0 < 5) continue;
            out.add(new int[]{x0, y0, x1, y1});
        }
        return out;
    }

    /** 8 邻域连通域，返回 {minX,minY,maxX,maxY}（需有一定面积与高度，滤掉噪点） */
    private static List<int[]> components(boolean[] bin, int w, int h) {
        List<int[]> out = new ArrayList<int[]>();
        boolean[] seen = new boolean[w * h];
        int[] stack = new int[w * h];
        for (int i = 0; i < w * h; i++) {
            if (!bin[i] || seen[i]) continue;
            int sp = 0;
            stack[sp++] = i;
            seen[i] = true;
            int minX = w, minY = h, maxX = -1, maxY = -1, cnt = 0;
            while (sp > 0) {
                int p = stack[--sp];
                int x = p % w, y = p / w;
                cnt++;
                if (x < minX) minX = x;
                if (x > maxX) maxX = x;
                if (y < minY) minY = y;
                if (y > maxY) maxY = y;
                for (int dy = -1; dy <= 1; dy++) {
                    int ny = y + dy;
                    if (ny < 0 || ny >= h) continue;
                    for (int dx = -1; dx <= 1; dx++) {
                        int nx = x + dx;
                        if (nx < 0 || nx >= w) continue;
                        int q = ny * w + nx;
                        if (bin[q] && !seen[q]) {
                            seen[q] = true;
                            if (sp < stack.length) stack[sp++] = q;
                        }
                    }
                }
            }
            if (cnt >= 8 && (maxY - minY) >= 4) {
                out.add(new int[]{minX, minY, maxX, maxY});
            }
        }
        return out;
    }

    /** 同一视觉行的小块合并成一个文本框：纵向重叠 > 40% 且横向间距 < 0.8 倍行高
     *  （保持原实现：改成「按 y 排序 + 提前 break」的版本实测会漏掉两条长行，正确性优先） */
    private static List<int[]> mergeLines(List<int[]> comps) {
        List<int[]> cur = new ArrayList<int[]>(comps);
        for (int pass = 0; pass < 4; pass++) {
            List<int[]> next = new ArrayList<int[]>();
            boolean[] used = new boolean[cur.size()];
            for (int i = 0; i < cur.size(); i++) {
                if (used[i]) continue;
                int[] a = cur.get(i);
                used[i] = true;
                for (int j = i + 1; j < cur.size(); j++) {
                    if (used[j]) continue;
                    int[] b = cur.get(j);
                    int ah = a[3] - a[1], bh = b[3] - b[1];
                    int ov = Math.min(a[3], b[3]) - Math.max(a[1], b[1]);
                    int hmin = Math.min(ah, bh);
                    int gap = Math.max(a[0], b[0]) - Math.min(a[2], b[2]);
                    if (hmin > 0 && ov > hmin * 0.4f && gap < hmin * 0.8f) {
                        a = new int[]{Math.min(a[0], b[0]), Math.min(a[1], b[1]),
                                Math.max(a[2], b[2]), Math.max(a[3], b[3])};
                        used[j] = true;
                    }
                }
                next.add(a);
            }
            if (next.size() == cur.size()) break;
            cur = next;
        }
        Collections.sort(cur, new Comparator<int[]>() {
            public int compare(int[] a, int[] b) {
                if (a[1] != b[1]) return a[1] - b[1];
                return a[0] - b[0];
            }
        });
        return cur;
    }

    // ---------- 2) 识别：逐行裁图 → 归一到 48 高 → CRNN → CTC ----------

    private static String recLine(Bitmap src, int[] box) throws Exception {
        int x0 = box[0], y0 = box[1], x1 = box[2], y1 = box[3];
        int w = x1 - x0, h = y1 - y0;
        if (w < 2 || h < 4) return "";
        int rw = Math.max(8, Math.round(REC_H * w / (float) h));
        int n = Math.max(1, (rw + REC_MAXW - 1) / REC_MAXW);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < n; i++) {
            int cx0 = x0 + (int) ((long) w * i / n) - (i > 0 ? 6 : 0);
            int cx1 = x0 + (int) ((long) w * (i + 1) / n) + (i < n - 1 ? 6 : 0);
            cx0 = Math.max(x0, cx0);
            cx1 = Math.min(x1, cx1);
            if (cx1 - cx0 < 3) continue;
            String seg = recSlice(src, cx0, y0, cx1, y1);
            if (i > 0 && seg.length() > 0) {
                // 相邻段有 12px 重叠 → 接缝处会重复识别 1~2 个字，去重（审查 1-M11）
                String acc = sb.toString();
                int max = Math.min(3, Math.min(acc.length(), seg.length()));
                for (int k = max; k >= 1; k--) {
                    if (acc.endsWith(seg.substring(0, k))) {
                        seg = seg.substring(k);
                        break;
                    }
                }
            }
            sb.append(seg);
        }
        return sb.toString();
    }

    private static String recSlice(Bitmap src, int x0, int y0, int x1, int y1) throws Exception {
        int cw = x1 - x0, ch = y1 - y0;
        int rw = Math.max(8, Math.round(REC_H * cw / (float) ch));
        Bitmap crop = Bitmap.createBitmap(src, x0, y0, cw, ch);
        Bitmap scaled = Bitmap.createScaledBitmap(crop, rw, REC_H, true);
        if (scaled != crop) crop.recycle();   // 目标尺寸与源相同时会返回源对象，别误回收
        int[] px = new int[rw * REC_H];
        scaled.getPixels(px, 0, rw, 0, 0, rw, REC_H);
        if (scaled != src) scaled.recycle();

        float[] in = new float[3 * REC_H * rw];
        int area = REC_H * rw;
        for (int i = 0; i < area; i++) {
            int p = px[i];
            in[i] = (((p >> 16) & 255) / 255f - 0.5f) / 0.5f;
            in[area + i] = (((p >> 8) & 255) / 255f - 0.5f) / 0.5f;
            in[2 * area + i] = ((p & 255) / 255f - 0.5f) / 0.5f;
        }

        float[] out;
        long tsteps, ncls;
        OnnxTensor t = OnnxTensor.createTensor(env, FloatBuffer.wrap(in),
                new long[]{1, 3, REC_H, rw});
        try {
            Map<String, OnnxTensor> feed = new HashMap<String, OnnxTensor>();
            feed.put("x", t);
            OrtSession.Result r = recSess.run(feed);
            try {
                OnnxTensor ot = (OnnxTensor) r.get(0);
                long[] shp = ot.getInfo().getShape();
                tsteps = shp[1];
                ncls = shp[2];
                if (!keysWarned && ncls - 1 > chars.length) {
                    keysWarned = true;
                    Log.w(TAG, "keys mismatch: model " + (ncls - 1) + " classes vs keys "
                            + chars.length);
                }
                if ((long) tsteps * ncls > (1L << 26)) return "";   // 兜底：异常大的输出别硬解
                FloatBuffer fb = ot.getFloatBuffer();
                out = new float[(int) (tsteps * ncls)];
                fb.get(out);
            } finally {
                r.close();
            }
        } finally {
            t.close();
        }

        StringBuilder sb = new StringBuilder();
        int prev = -1;
        for (int ti = 0; ti < tsteps; ti++) {
            int base = (int) (ti * ncls);
            int best = 0;
            float bv = out[base];
            for (int c = 1; c < ncls; c++) {
                float v = out[base + c];
                if (v > bv) {
                    bv = v;
                    best = c;
                }
            }
            if (best != 0 && best != prev) {
                int ci = best - 1;
                if (ci >= 0 && ci < chars.length) sb.append(chars[ci]);
                else if (ci == chars.length) sb.append(' ');   // 模型多出来的那一类（PP-OCR 的 space）
            }
            prev = best;
        }
        return sb.toString();
    }
}
