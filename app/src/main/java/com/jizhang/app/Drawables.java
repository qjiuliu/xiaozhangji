package com.jizhang.app;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.DashPathEffect;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;

/**
 * 各主题「零件形态」要用的自绘 Drawable。
 * 原生 GradientDrawable 做不了：单边细线 / 偏移硬投影 / 上沿高光 / 网格与网点 / 内凹圆槽。
 */
public class Drawables {

    // ------------------------------------------------ 表格行：单边细线（原始结构感 / 莫兰迪）
    public static Drawable rules(final int fill, final int lineColor, final boolean top,
                                 final boolean bottom, final boolean dashed, final float radius) {
        return new Drawable() {
            final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            final RectF r = new RectF();

            public void draw(Canvas c) {
                r.set(getBounds());
                if (Color.alpha(fill) != 0) {
                    p.setStyle(Paint.Style.FILL);
                    p.setColor(fill);
                    p.setShader(null);
                    if (radius > 0) c.drawRoundRect(r, radius, radius, p);
                    else c.drawRect(r, p);
                }
                p.setStyle(Paint.Style.STROKE);
                p.setColor(lineColor);
                p.setStrokeWidth(1f);
                p.setShader(null);
                p.setPathEffect(dashed ? new DashPathEffect(new float[]{4, 4}, 0) : null);
                if (top) c.drawLine(r.left, r.top + .5f, r.right, r.top + .5f, p);
                if (bottom) c.drawLine(r.left, r.bottom - .5f, r.right, r.bottom - .5f, p);
                p.setPathEffect(null);
            }

            public void setAlpha(int a) { }
            public void setColorFilter(android.graphics.ColorFilter cf) { }
            public int getOpacity() { return android.graphics.PixelFormat.TRANSLUCENT; }
        };
    }

    // ------------------------------------------------ 硬投影：偏移实心影 + 描边（编辑式极繁）
    public static Drawable hard(final int fill, final int stroke, final float radius,
                                final int strokeW, final int dx, final int dy, final int shadow) {
        return new Drawable() {
            final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            final RectF r = new RectF();

            public void draw(Canvas c) {
                r.set(getBounds());
                float rw = Math.max(0, r.width() - dx - strokeW);
                float rh = Math.max(0, r.height() - dy - strokeW);
                p.setStyle(Paint.Style.FILL);
                p.setColor(shadow);
                c.drawRoundRect(new RectF(r.left + dx, r.top + dy, r.left + dx + rw, r.top + dy + rh),
                        radius, radius, p);
                RectF card = new RectF(r.left, r.top, r.left + rw, r.top + rh);
                p.setColor(fill);
                c.drawRoundRect(card, radius, radius, p);
                if (strokeW > 0) {
                    p.setStyle(Paint.Style.STROKE);
                    p.setColor(stroke);
                    p.setStrokeWidth(strokeW);
                    float i = strokeW / 2f;
                    c.drawRoundRect(new RectF(card.left + i, card.top + i, card.right - i, card.bottom - i),
                            radius, radius, p);
                }
            }

            public void setAlpha(int a) { }
            public void setColorFilter(android.graphics.ColorFilter cf) { }
            public int getOpacity() { return android.graphics.PixelFormat.TRANSLUCENT; }
        };
    }

    // ------------------------------------------------ 上沿高光 + 发光线（夜灯）
    public static Drawable lift(final int fill, final float radius, final int hi, final int lineColor) {
        return new Drawable() {
            final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            final RectF r = new RectF();

            public void draw(Canvas c) {
                r.set(getBounds());
                p.setStyle(Paint.Style.FILL);
                p.setShader(null);
                p.setColor(fill);
                c.drawRoundRect(r, radius, radius, p);
                p.setShader(new LinearGradient(0, r.top, 0, r.top + r.height() * .55f,
                        hi, 0x00FFFFFF, Shader.TileMode.CLAMP));
                c.drawRoundRect(r, radius, radius, p);
                p.setShader(null);
                if (Color.alpha(lineColor) != 0) {
                    p.setStyle(Paint.Style.STROKE);
                    p.setStrokeWidth(1f);
                    p.setColor(lineColor);
                    c.drawRoundRect(new RectF(r.left + .5f, r.top + .5f, r.right - .5f, r.bottom - .5f),
                            radius, radius, p);
                }
            }

            public void setAlpha(int a) { }
            public void setColorFilter(android.graphics.ColorFilter cf) { }
            public int getOpacity() { return android.graphics.PixelFormat.TRANSLUCENT; }
        };
    }

    // ------------------------------------------------ 内凹圆槽（软浮雕的图标）
    public static Drawable insetCircle(final int fill, final int dark, final int light) {
        return new Drawable() {
            final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

            public void draw(Canvas c) {
                RectF b = new RectF(getBounds());
                float cx = b.centerX(), cy = b.centerY();
                float rad = Math.min(b.width(), b.height()) / 2f;
                p.setStyle(Paint.Style.FILL);
                p.setShader(null);
                p.setColor(fill);
                c.drawCircle(cx, cy, rad, p);
                p.setShader(new RadialGradient(cx - rad * .35f, cy - rad * .35f, rad * 2.1f,
                        new int[]{light, 0x00FFFFFF, dark}, new float[]{0f, .55f, 1f}, Shader.TileMode.CLAMP));
                c.drawCircle(cx, cy, rad, p);
                p.setShader(null);
            }

            public void setAlpha(int a) { }
            public void setColorFilter(android.graphics.ColorFilter cf) { }
            public int getOpacity() { return android.graphics.PixelFormat.TRANSLUCENT; }
        };
    }

    // ------------------------------------------------ 细圆环 + 填充（莫兰迪的图标）
    public static Drawable ring(final int fill, final int ringColor, final float w) {
        return new Drawable() {
            final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            final RectF r = new RectF();

            public void draw(Canvas c) {
                r.set(getBounds());
                float rad = Math.min(r.width(), r.height()) / 2f;
                if (Color.alpha(fill) != 0) {
                    p.setStyle(Paint.Style.FILL);
                    p.setColor(fill);
                    c.drawCircle(r.centerX(), r.centerY(), rad, p);
                }
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(w);
                p.setColor(ringColor);
                c.drawCircle(r.centerX(), r.centerY(), rad - w / 2f, p);
            }

            public void setAlpha(int a) { }
            public void setColorFilter(android.graphics.ColorFilter cf) { }
            public int getOpacity() { return android.graphics.PixelFormat.TRANSLUCENT; }
        };
    }

    // ------------------------------------------------ 画布纹理：网格 / 网点+斜纹 / 径向光晕
    public static Drawable texture(final int base, final int baseBottom, final int kind,
                                   final int accent, final float density) {
        return new Drawable() {
            final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

            public void draw(Canvas c) {
                RectF b = new RectF(getBounds());
                if (baseBottom != 0 && baseBottom != base) {
                    p.setStyle(Paint.Style.FILL);
                    p.setShader(new LinearGradient(0, b.top, 0, b.bottom, base, baseBottom, Shader.TileMode.CLAMP));
                    c.drawRect(b, p);
                    p.setShader(null);
                } else {
                    p.setStyle(Paint.Style.FILL);
                    p.setColor(base);
                    c.drawRect(b, p);
                }
                if (kind == Theme.TEX_GLOW) {
                    p.setShader(new RadialGradient(b.width() * .82f, b.top + b.height() * .05f,
                            b.width() * .85f, withAlpha(accent, 46), 0x00FFFFFF, Shader.TileMode.CLAMP));
                    c.drawRect(b, p);
                    p.setShader(new RadialGradient(b.width() * .06f, b.bottom, b.width() * .7f,
                            withAlpha(accent, 30), 0x00FFFFFF, Shader.TileMode.CLAMP));
                    c.drawRect(b, p);
                    p.setShader(null);
                    return;
                }
                if (kind == Theme.TEX_GRID) {
                    p.setStyle(Paint.Style.STROKE);
                    p.setStrokeWidth(1f);
                    p.setColor(withAlpha(accent, 30));
                    float step = 26 * density;
                    for (float x = 0; x < b.width(); x += step) c.drawLine(x, b.top, x, b.bottom, p);
                    for (float y = b.top; y < b.bottom; y += step) c.drawLine(b.left, y, b.right, y, p);
                    p.setShader(new RadialGradient(b.width() * .94f, b.top + b.height() * .06f,
                            b.width() * .8f, withAlpha(accent, 40), 0x00FFFFFF, Shader.TileMode.CLAMP));
                    p.setStyle(Paint.Style.FILL);
                    c.drawRect(b, p);
                    p.setShader(null);
                    return;
                }
                if (kind == Theme.TEX_DOTS) {
                    p.setStyle(Paint.Style.STROKE);
                    p.setStrokeWidth(1f);
                    p.setColor(withAlpha(accent, 26));
                    float gap = 9 * density;
                    for (float x = -b.height(); x < b.width(); x += gap) {
                        c.drawLine(x, b.bottom, x + b.height(), b.top, p);
                    }
                    p.setStyle(Paint.Style.FILL);
                    p.setColor(withAlpha(accent, 90));
                    float step = 6 * density;
                    for (float y = b.top; y < b.bottom; y += step) {
                        for (float x = 0; x < b.width(); x += step) c.drawCircle(x, y, 1.05f, p);
                    }
                }
            }

            public void setAlpha(int a) { }
            public void setColorFilter(android.graphics.ColorFilter cf) { }
            public int getOpacity() { return android.graphics.PixelFormat.OPAQUE; }
        };
    }

    // ------------------------------------------------ 顶栏装饰线（规格线 / 琥珀线 / 双色套印条）
    public static Drawable statusLine(final int kind, final int primary, final int deep, final int density) {
        return new Drawable() {
            final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

            public void draw(Canvas c) {
                RectF b = new RectF(getBounds());
                p.setStyle(Paint.Style.FILL);
                if (kind == Theme.LINE_SPEC) {
                    c.drawRect(b.left, b.top, b.left + b.width() * .58f, b.bottom, colored(primary));
                    p.setColor(withAlpha(primary, 70));
                    c.drawRect(b.left + b.width() * .58f, b.top, b.right, b.bottom, p);
                } else if (kind == Theme.LINE_SPLIT) {
                    c.drawRect(b.left, b.top, b.left + b.width() * .34f, b.bottom, colored(primary));
                    c.drawRect(b.left + b.width() * .34f, b.top, b.right, b.bottom, colored(deep));
                } else if (kind == Theme.LINE_AMBER) {
                    p.setShader(new LinearGradient(b.left, 0, b.right, 0,
                            0x00FFFFFF, primary, Shader.TileMode.CLAMP));
                    c.drawRect(b, p);
                    p.setShader(null);
                }
            }

            public void setAlpha(int a) { }
            public void setColorFilter(android.graphics.ColorFilter cf) { }
            public int getOpacity() { return android.graphics.PixelFormat.TRANSLUCENT; }
        };
    }

    // ------------------------------------------------ 小工具
    private static Paint colored(int c) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setStyle(Paint.Style.FILL);
        p.setColor(c);
        return p;
    }

    public static int withAlpha(int color, int alpha) {
        return (color & 0x00FFFFFF) | (alpha << 24);
    }

    /** 路径：给 ripple 用的圆角遮罩 */
    public static Path roundPath(RectF r, float radius) {
        Path p = new Path();
        p.addRoundRect(r, radius, radius, Path.Direction.CW);
        return p;
    }
}
