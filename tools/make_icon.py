"""生成记账本 App 的启动图标（自适应 + 传统位图）"""
import os
from PIL import Image, ImageDraw, ImageFont

RES = r"D:\Tool\Object\JiZhangApp\app\src\main\res"
FONT = "C:/Windows/Fonts/arialbd.ttf"
BLUE_TOP = (0x25, 0x63, 0xEB)
BLUE_BOTTOM = (0x4F, 0x46, 0xE5)
SS = 4  # 超采样


def rounded_gradient(size, radius_ratio, top, bottom):
    s = size * SS
    grad = Image.new("RGB", (s, s))
    d = ImageDraw.Draw(grad)
    for y in range(s):
        t = y / max(1, s - 1)
        col = tuple(int(top[i] + (bottom[i] - top[i]) * t) for i in range(3))
        d.line([(0, y), (s, y)], fill=col)
    mask = Image.new("L", (s, s), 0)
    ImageDraw.Draw(mask).rounded_rectangle(
        [0, 0, s - 1, s - 1], radius=int(s * radius_ratio), fill=255)
    out = Image.new("RGBA", (s, s), (0, 0, 0, 0))
    out.paste(grad, (0, 0), mask)
    return out.resize((size, size), Image.LANCZOS)


def draw_yen(img, ratio, color=(255, 255, 255, 255)):
    s = img.size[0]
    f = ImageFont.truetype(FONT, int(s * ratio))
    d = ImageDraw.Draw(img)
    txt = "\u00a5"
    bb = d.textbbox((0, 0), txt, font=f)
    d.text(((s - (bb[2] - bb[0])) / 2 - bb[0], (s - (bb[3] - bb[1])) / 2 - bb[1]),
           txt, font=f, fill=color)
    return img


SIZES = {"mdpi": 48, "hdpi": 72, "xhdpi": 96, "xxhdpi": 144, "xxxhdpi": 192}

for dpi, px in SIZES.items():
    folder = os.path.join(RES, "mipmap-" + dpi)
    os.makedirs(folder, exist_ok=True)

    # 传统图标：整块圆角方块
    legacy = draw_yen(rounded_gradient(px, 0.22, BLUE_TOP, BLUE_BOTTOM), 0.60)
    legacy.save(os.path.join(folder, "ic_launcher.png"))

    # 自适应前景：透明底，符号居中在安全区内（约 60% 画布）
    s = px * SS
    fg = Image.new("RGBA", (s, s), (0, 0, 0, 0))
    tmp = draw_yen(rounded_gradient(int(s * 0.62), 0.24, BLUE_TOP, BLUE_BOTTOM), 0.60)
    fg.paste(tmp, ((s - tmp.size[0]) // 2, (s - tmp.size[1]) // 2), tmp)
    fg.resize((px, px), Image.LANCZOS).save(os.path.join(folder, "ic_launcher_fg.png"))

# 自适应图标描述
anydpi = os.path.join(RES, "mipmap-anydpi-v26")
os.makedirs(anydpi, exist_ok=True)
with open(os.path.join(anydpi, "ic_launcher.xml"), "w", encoding="utf-8") as f:
    f.write('<?xml version="1.0" encoding="utf-8"?>\n'
            '<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">\n'
            '    <background android:drawable="@color/icon_bg" />\n'
            '    <foreground android:drawable="@mipmap/ic_launcher_fg" />\n'
            '</adaptive-icon>\n')

print("icons written:", sorted(os.listdir(RES)))
