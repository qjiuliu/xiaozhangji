package com.jizhang.app;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PathMeasure;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.View;
import android.view.animation.LinearInterpolator;

/**
 * 开机动画（1.5s，纯 Canvas 绘制，不引资源、不改布局）。
 *
 * 0–280ms   猫从下方升起
 * 200–460   金币落下砸在头顶
 * 460–660   猫被压扁（9%）、眯眼 ＞＜、两侧冲击线
 * 460–840   ¥ 从左到右描出
 * 640–900   一道高光斜扫过币面
 * 780–920   猫眨眼
 * 900–1160  「小账记」逐字浮现
 * 1080–1300 副标
 * 1320–1500 先退图形、再退底色，交棒主界面
 *
 * 坐标沿用设计稿（SVG viewBox 200×200），绘制时整体缩放到 logo 尺寸。
 */
public class SplashView extends View {

    public interface OnFinish { void onFinish(); }

    /** 与 design/splash-demo2.html 完全一致的时长 */
    public static final long DURATION = 1500L;

    private static final float VW = 200f;          // viewBox 边长
    private static final float FACE_CY = 130f;
    private static final float FACE_RX = 60f, FACE_RY = 57f;
    private static final float COIN_CY = 44f, COIN_R = 28f;
    private static final float BASE_Y = 186f;      // 压缩基准（脸底）

    private final Theme th;
    private final OnFinish cb;
    private final float density;

    private final int bgColor, catFill, catLine, blushColor, inkColor, mutedColor;
    private final int coinA, coinB, coinInk;
    private final float lineW;
    private final boolean flatCoin, hasShadow;

    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint st = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint tp = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint sh = new Paint(Paint.ANTI_ALIAS_FLAG);

    private final Path earL = new Path(), earR = new Path();
    private final Path innerL = new Path(), innerR = new Path();
    private final Path stripe = new Path(), whisk = new Path();
    private final Path mouth = new Path(), nose = new Path();
    private final Path yenPath = new Path(), yenDraw = new Path();
    private final Path coinClip = new Path();
    private final Path squint = new Path();
    private final RectF oval = new RectF();
    private final RectF coinRect = new RectF();
    private final RectF arcRect = new RectF();

    private PathMeasure yenPm;
    private float yenLen;

    private LinearGradient coinGrad;
    private RadialGradient coinShine;
    private LinearGradient glossGrad;

    private float t = 0f;
    private ValueAnimator anim;
    private boolean finished = false;

    public SplashView(Context c, Theme theme, OnFinish done) {
        super(c);
        this.th = theme;
        this.cb = done;
        this.density = c.getResources().getDisplayMetrics().density;

        bgColor = th.canvas;
        inkColor = th.ink;
        mutedColor = th.muted;
        catLine = th.primary;
        catFill = "morandi".equals(th.id) ? th.canvas
                : "night".equals(th.id) ? th.surface2 : th.surface;
        blushColor = mix(th.primarySoft, th.primary, 0.28f);
        coinInk = th.heroText;

        flatCoin = "raw".equals(th.id) || "maximal".equals(th.id);
        hasShadow = !("raw".equals(th.id) || "maximal".equals(th.id) || "morandi".equals(th.id));
        lineW = "maximal".equals(th.id) ? 2.6f : "raw".equals(th.id) ? 2.2f
                : "morandi".equals(th.id) ? 1.8f : 2.0f;

        coinA = flatCoin ? th.primary : mix(th.primary, 0xFFFFFFFF, 0.18f);
        coinB = flatCoin ? th.primary : mix(th.primary, 0xFF000000, 0.26f);

        // ---- 形状（viewBox 坐标）----
        earL.moveTo(58, 96); earL.lineTo(44, 38); earL.quadTo(42, 29, 51, 33); earL.lineTo(96, 62); earL.close();
        earR.moveTo(142, 96); earR.lineTo(156, 38); earR.quadTo(158, 29, 149, 33); earR.lineTo(104, 62); earR.close();
        innerL.moveTo(62, 86); innerL.lineTo(53, 51); innerL.lineTo(84, 66); innerL.close();
        innerR.moveTo(138, 86); innerR.lineTo(147, 51); innerR.lineTo(116, 66); innerR.close();

        stripe.moveTo(90, 88); stripe.quadTo(94, 95, 89, 101);
        stripe.moveTo(110, 88); stripe.quadTo(106, 95, 111, 101);

        whisk.moveTo(52, 124); whisk.lineTo(28, 117);
        whisk.moveTo(52, 133); whisk.lineTo(27, 134);
        whisk.moveTo(148, 124); whisk.lineTo(172, 117);
        whisk.moveTo(148, 133); whisk.lineTo(173, 134);

        mouth.moveTo(100, 142); mouth.quadTo(91, 151, 83, 144);
        mouth.moveTo(100, 142); mouth.quadTo(109, 151, 117, 144);

        nose.moveTo(95, 136); nose.lineTo(105, 136); nose.lineTo(100, 142); nose.close();

        squint.moveTo(71, 117); squint.lineTo(86, 124); squint.lineTo(71, 131);
        squint.moveTo(129, 117); squint.lineTo(114, 124); squint.lineTo(129, 131);

        yenPath.moveTo(89, 32); yenPath.lineTo(100, 47); yenPath.lineTo(111, 32);
        yenPath.moveTo(100, 47); yenPath.lineTo(100, 59);
        yenPath.moveTo(91, 52); yenPath.lineTo(109, 52);
        yenPath.moveTo(91, 58); yenPath.lineTo(109, 58);
        yenPm = new PathMeasure(yenPath, false);
        yenLen = yenPm.getLength();

        coinClip.addCircle(100, COIN_CY, COIN_R, Path.Direction.CW);

        // ---- 画笔 ----
        p.setStyle(Paint.Style.FILL);
        st.setStyle(Paint.Style.STROKE);
        st.setStrokeCap(Paint.Cap.ROUND);
        st.setStrokeJoin(Paint.Join.ROUND);
        tp.setTextAlign(Paint.Align.LEFT);
        sh.setStyle(Paint.Style.FILL);

        // ---- 渐变（颜色定死，不每帧重建）----
        coinGrad = new LinearGradient(72, 16, 120, 72, coinA, coinB, Shader.TileMode.CLAMP);
        coinShine = new RadialGradient(91, 28, 38,
                0x73FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP);
        glossGrad = new LinearGradient(0, 0, 26, 0,
                new int[]{0x00FFFFFF, 0xCCFFFFFF, 0x00FFFFFF}, new float[]{0f, .5f, 1f},
                Shader.TileMode.CLAMP);

        setClickable(true);   // 动画期间吃掉触摸，避免误点主界面
        setFocusable(false);
    }

    public void start() {
        stop();
        t = 0f;
        finished = false;
        anim = ValueAnimator.ofFloat(0f, DURATION);
        anim.setDuration(DURATION);
        anim.setInterpolator(new LinearInterpolator());
        anim.addUpdateListener(a -> {
            t = (Float) a.getAnimatedValue();
            setAlpha(splashAlpha(t));
            postInvalidateOnAnimation();
        });
        anim.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(android.animation.Animator a) {
                if (!finished) {
                    finished = true;
                    if (cb != null) cb.onFinish();
                }
            }
        });
        setAlpha(1f);
        anim.start();
    }

    /** 调试用：直接把进度钉在某一刻（配合 adb --ei splash_t 800 截图检查） */
    public void freezeAt(float ms) {
        stop();
        t = Math.max(0f, Math.min(DURATION - 1f, ms));
        setAlpha(splashAlpha(t));
        invalidate();
        postDelayed(new Runnable() {
            @Override public void run() { invalidate(); }
        }, 120);
    }

    public void stop() {
        if (anim != null) {
            anim.removeAllUpdateListeners();
            anim.removeAllListeners();
            anim.cancel();
            anim = null;
        }
    }

    // ================= 缓动 =================

    private static float clamp(float x) { return Math.min(1f, Math.max(0f, x)); }
    private static float seg(float t, float a, float b) { return clamp((t - a) / (b - a)); }
    private static float outCubic(float x) { return 1f - (float) Math.pow(1 - x, 3); }
    private static float inOutCubic(float x) {
        return x < .5f ? 4 * x * x * x : 1f - (float) Math.pow(-2 * x + 2, 3) / 2f;
    }

    private float splashAlpha(float t) {
        float out = seg(t, 1320, 1500);
        return 1f - inOutCubic(clamp((out - 0.34f) / 0.66f));
    }

    private static int mix(int a, int b, float f) {
        int aa = (int) (((a >> 24) & 0xFF) + (((b >> 24) & 0xFF) - ((a >> 24) & 0xFF)) * f);
        int rr = (int) (((a >> 16) & 0xFF) + (((b >> 16) & 0xFF) - ((a >> 16) & 0xFF)) * f);
        int gg = (int) (((a >> 8) & 0xFF) + (((b >> 8) & 0xFF) - ((a >> 8) & 0xFF)) * f);
        int bb = (int) ((a & 0xFF) + ((b & 0xFF) - (a & 0xFF)) * f);
        return (aa << 24) | (rr << 16) | (gg << 8) | bb;
    }

    private static int withAlpha(int color, float a) {
        return (color & 0x00FFFFFF) | (((int) (clamp(a) * 255)) << 24);
    }

    // ================= 绘制 =================

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        invalidate();      // 尺寸就绪后补一次（freeze 调试时首帧可能是 0×0）
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int w = getWidth(), h = getHeight();
        if (w == 0 || h == 0) return;

        canvas.drawColor(bgColor);

        float out = seg(t, 1320, 1500);
        float contentA = 1f - outCubic(clamp(out / 0.42f));
        if (contentA <= 0.002f) return;
        if (t >= DURATION) return;

        float s = w * 0.756f / VW;          // logo 尺寸与设计稿等比
        float lx = w / 2f - 100f * s;
        float ly = h * 0.43f - 100f * s;

        canvas.save();
        canvas.translate(lx, ly);
        canvas.scale(s, s);

        drawCat(canvas, contentA);
        drawCoin(canvas, contentA);
        drawImpact(canvas, contentA);

        canvas.restore();

        drawTexts(canvas, w, h, contentA);
    }

    /** 猫：升起 + 被砸压扁 */
    private void drawCat(Canvas canvas, float ca) {
        float rise = outCubic(seg(t, 40, 280));
        float catY = 84f * (1f - rise);
        float hit = seg(t, 460, 660);
        float wob = (float) Math.sin(hit * Math.PI) * (1f - hit * 0.55f);
        float sy = 1f - 0.105f * wob;
        float sx = 1f + 0.065f * wob;
        float a = clamp(rise * 1.6f) * ca;

        canvas.save();
        canvas.translate(0, catY);
        canvas.translate(100, BASE_Y);
        canvas.scale(sx, sy);
        canvas.translate(-100, -BASE_Y);

        // 地面阴影
        if (hasShadow) {
            sh.setColor("night".equals(th.id) ? withAlpha(th.primary, .20f * a) : withAlpha(th.primary, .085f * a));
            oval.set(100 - 66, BASE_Y - 4, 100 + 66, BASE_Y + 14);
            canvas.drawOval(oval, sh);
        }

        // 耳朵
        p.setColor(withAlpha(catFill, a));
        st.setColor(withAlpha(catLine, a));
        st.setStrokeWidth(lineW);
        canvas.drawPath(earL, p); canvas.drawPath(earL, st);
        canvas.drawPath(earR, p); canvas.drawPath(earR, st);

        // 内耳
        p.setColor(withAlpha(blushColor, a * .75f));
        canvas.drawPath(innerL, p);
        canvas.drawPath(innerR, p);

        // 脸
        oval.set(100 - FACE_RX, FACE_CY - FACE_RY, 100 + FACE_RX, FACE_CY + FACE_RY);
        p.setColor(withAlpha(catFill, a));
        canvas.drawOval(oval, p);
        st.setColor(withAlpha(catLine, a));
        st.setStrokeWidth(lineW);
        canvas.drawOval(oval, st);

        // 额头虎斑
        st.setColor(withAlpha(catLine, a * .5f));
        st.setStrokeWidth(2.2f);
        canvas.drawPath(stripe, st);

        // 胡须
        st.setColor(withAlpha(inkColor, a * .25f));
        st.setStrokeWidth(1.8f);
        canvas.drawPath(whisk, st);

        // 腮红（暗色主题用琥珀色淡光，不用实色，否则像两块污渍）
        boolean night = "night".equals(th.id);
        p.setColor(night ? withAlpha(th.primary, a * .22f) : withAlpha(blushColor, a * .62f));
        canvas.drawCircle(56, 147, 12.5f, p);
        canvas.drawCircle(144, 147, 12.5f, p);

        // ---- 眼 ----
        float squintP = (t >= 460f && t <= 662f) ? 1f : 0f;   // 二值切换：砸中那一下就变脸，不做交叉淡入（中间态会糊）
        float bk = seg(t, 780, 920);
        float ry = 1.4f + 6.6f * Math.abs((float) Math.cos(bk * Math.PI));
        float eyeA = a * (1f - squintP);

        if (eyeA > 0.01f) {
            p.setColor(withAlpha(night ? th.primary : inkColor, eyeA));
            oval.set(78 - 7, 124 - ry, 78 + 7, 124 + ry);
            canvas.drawOval(oval, p);
            oval.set(122 - 7, 124 - ry, 122 + 7, 124 + ry);
            canvas.drawOval(oval, p);

            float hiA = eyeA * clamp((ry - 2f) / 4f);
            if (hiA > 0.01f) {
                p.setColor(withAlpha(0xFFFFFFFF, hiA * .92f));
                canvas.drawCircle(75.6f, 120.4f, 2.6f, p);
                canvas.drawCircle(119.6f, 120.4f, 2.6f, p);
            }
        }

        // 眯眼 ＞＜
        if (squintP > 0.5f) {
            st.setColor(withAlpha(night ? th.primary : inkColor, a));
            st.setStrokeWidth(3f);
            canvas.drawPath(squint, st);
        }

        // 鼻 + 嘴
        p.setColor(withAlpha(coinB, a));
        canvas.drawPath(nose, p);
        st.setColor(withAlpha(inkColor, a * .75f));
        st.setStrokeWidth(2.6f);
        canvas.drawPath(mouth, st);

        canvas.restore();
    }

    /** 金币：落下 + 弹跳 + ¥ 描出 + 高光扫过 */
    private void drawCoin(Canvas canvas, float ca) {
        float drop = outCubic(seg(t, 200, 460));
        float coinY = -280f * (1f - drop)
                - 20f * (float) Math.sin(clamp(seg(t, 500, 680)) * Math.PI);
        float a = clamp(seg(t, 200, 270)) * ca;

        canvas.save();
        canvas.translate(0, coinY);

        // 币身
        p.setColor(0xFFFFFFFF);
        p.setShader(coinGrad);
        canvas.drawCircle(100, COIN_CY, COIN_R, p);
        p.setShader(null);

        // 柔光
        p.setShader(coinShine);
        canvas.drawCircle(100, COIN_CY, COIN_R, p);
        p.setShader(null);

        // 内圈
        st.setColor(0x3DFFFFFF);
        st.setStrokeWidth(1.4f);
        canvas.drawCircle(100, COIN_CY, 23f, st);

        // 高光弧
        arcRect.set(100 - 23, COIN_CY - 23, 100 + 23, COIN_CY + 23);
        st.setColor(0x80FFFFFF);
        st.setStrokeWidth(2.6f);
        canvas.drawArc(arcRect, -142, 58, false, st);

        // 扫光
        float gp = seg(t, 640, 900);
        if (gp > 0 && gp < 1) {
            canvas.save();
            canvas.clipPath(coinClip);
            canvas.rotate(20, 100, COIN_CY);
            float gx = -80 + 260 * gp;
            canvas.translate(gx, 0);
            p.setShader(glossGrad);
            canvas.drawRect(0, COIN_CY - 40, 26, COIN_CY + 40, p);
            p.setShader(null);
            canvas.restore();
        }

        // ¥ 描出
        float yenP = outCubic(seg(t, 460, 840));
        if (yenP > 0.001f) {
            yenDraw.reset();
            if (yenP >= 0.999f) {
                yenDraw.addPath(yenPath);
            } else {
                yenPm.getSegment(0, yenLen * yenP, yenDraw, true);
            }
            st.setColor(withAlpha(coinInk, ca));
            st.setStrokeWidth(3.1f);
            canvas.drawPath(yenDraw, st);
        }

        canvas.restore();
    }

    /** 砸中的冲击线 */
    private void drawImpact(Canvas canvas, float ca) {
        float iP = seg(t, 450, 630);
        if (iP <= 0 || iP >= 1) return;
        float a = (float) Math.sin(iP * Math.PI) * 0.9f * ca;
        st.setColor(withAlpha(th.primary, a));
        st.setStrokeWidth(3.2f);
        float dy = iP * 9f;
        canvas.drawLine(68, 64 + dy, 48, 73 + dy, st);
        canvas.drawLine(132, 64 + dy, 152, 73 + dy, st);
    }

    /** 字标 + 副标（屏幕坐标，不随 logo 缩放） */
    private void drawTexts(Canvas canvas, int w, int h, float ca) {
        float k = w / 324f;                   // 设计稿 324dp 宽 → 当前宽度
        float yTop = h * 0.43f + 150f * k;
        float size = 26f * k;
        float gap = 2f * k;
        float letter = size * 0.1f;

        tp.setTextSize(size);
        tp.setTypeface("raw".equals(th.id) ? android.graphics.Typeface.MONOSPACE
                : "maximal".equals(th.id) ? android.graphics.Typeface.SERIF
                : android.graphics.Typeface.DEFAULT_BOLD);
        tp.setFakeBoldText(false);

        String[] cs = {"小", "账", "记"};
        float total = 0;
        float[] cw = new float[cs.length];
        for (int i = 0; i < cs.length; i++) {
            cw[i] = tp.measureText(cs[i]);
            total += cw[i];
        }
        total += letter * (cs.length - 1) + gap * (cs.length - 1);

        float x = w / 2f - total / 2f;
        Paint.FontMetrics fm = tp.getFontMetrics();
        float baseline = yTop - fm.ascent;

        for (int i = 0; i < cs.length; i++) {
            float pr = outCubic(seg(t, 900 + i * 54, 900 + i * 54 + 250));
            if (pr > 0.01f) {
                tp.setColor(withAlpha(inkColor, pr * ca));
                canvas.drawText(cs[i], x, baseline + 12f * k * (1f - pr), tp);
            }
            x += cw[i] + letter + gap;
        }

        // 副标
        float tp2 = outCubic(seg(t, 1080, 1300));
        if (tp2 > 0.01f) {
            tp.setTextSize(10.5f * k);
            tp.setTypeface(android.graphics.Typeface.DEFAULT);
            tp.setFakeBoldText(false);
            tp.setLetterSpacing(0.30f);
            tp.setColor(withAlpha(mutedColor, tp2 * ca));
            String s = "记一笔 · 数据只存本机";
            float tw = tp.measureText(s);
            float ty = h * 0.43f + 194f * k + 7f * k * (1f - tp2);
            Paint.FontMetrics fm2 = tp.getFontMetrics();
            canvas.drawText(s, w / 2f - tw / 2f, ty - fm2.ascent, tp);
            tp.setLetterSpacing(0f);
        }
    }
}
