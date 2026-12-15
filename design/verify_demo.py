# -*- coding: utf-8 -*-
"""按 hash 逐个界面截图设计稿 + 收集 console/pageerror（自检用）"""
import pathlib
import sys

from playwright.sync_api import sync_playwright

SRC = pathlib.Path(sys.argv[1]).resolve()
OUT = pathlib.Path(sys.argv[2]).resolve()
OUT.mkdir(parents=True, exist_ok=True)
SHOTS = ["agenda", "list", "add", "stats", "detail", "empty", "menu", "del", "date", "saved", "backup", "theme"]

errors = []


def launch(p):
    for chan in (None, "msedge", "chrome"):
        try:
            b = p.chromium.launch(channel=chan) if chan else p.chromium.launch()
            print("launched:", chan or "bundled chromium")
            return b
        except Exception as exc:
            print("launch failed:", chan or "bundled", type(exc).__name__)
    return None


with sync_playwright() as p:
    browser = launch(p)
    if browser is None:
        print("no browser")
        raise SystemExit(3)
    page = browser.new_page(viewport={"width": 1500, "height": 1000}, device_scale_factor=1)
    page.on("console", lambda m: errors.append("%s: %s" % (m.type, m.text)) if m.type in ("error", "warning") else None)
    page.on("pageerror", lambda e: errors.append("pageerror: %s" % e))
    for s in SHOTS:
        page.goto(SRC.as_uri() + "#" + s)
        page.wait_for_timeout(900)
        t = OUT / ("%s.png" % s)
        page.screenshot(path=str(t), full_page=True)
        print("OK %-8s %8d bytes  %s" % (s, t.stat().st_size, t))
    # 日程页：滚到中间，验证「左侧日期吸顶 + 被下一天顶出」的真实渲染
    page.goto(SRC.as_uri() + "#agenda")
    page.wait_for_timeout(700)
    page.evaluate("()=>{document.querySelectorAll('.phone .scroll').forEach(e=>{e.scrollTop=300})}")
    page.wait_for_timeout(450)
    page.screenshot(path=str(OUT / "agenda-scroll.png"), full_page=True)
    print("OK agenda-scroll", (OUT / "agenda-scroll.png").stat().st_size)
    stick = page.evaluate("""()=>Array.from(document.querySelectorAll('.phone')).map(p=>{
        const box = p.querySelector('.scroll').getBoundingClientRect();
        const rs = Array.from(p.querySelectorAll('.arail')).map(r=>({
          d: r.querySelector('b').textContent,
          g: Math.round(r.getBoundingClientRect().top - box.top)}));
        const atTop = rs.filter(x=>x.g<=1 && x.g>-70).map(x=>x.d);
        return {railCount: rs.length, firstRailGap: rs[0].g, stickingAtTop: atTop};
      })""")
    print("STICKY:", stick)
    rails = page.evaluate("""()=>Array.from(document.querySelectorAll('.phone'))[0]
      ? Array.from(document.querySelectorAll('.phone')).map(p=>{
          const box = p.querySelector('.scroll').getBoundingClientRect();
          return Array.from(p.querySelectorAll('.arail')).map(r=>({
            day: r.querySelector('b').textContent,
            gap: Math.round(r.getBoundingClientRect().top - box.top),
            p: r.style.getPropertyValue('--p'),
            color: getComputedStyle(r.querySelector('b')).color}));
        }) : []""")
    print("RAIL-COLORS:", rails)
    # 顶部（未滚动）时的日期颜色：第一个应该是主色，后面的应该是次要色
    page.goto(SRC.as_uri() + "#agenda")
    page.wait_for_timeout(700)
    top_colors = page.evaluate("""()=>Array.from(document.querySelectorAll('.phone')).map(p=>{
        const box = p.querySelector('.scroll').getBoundingClientRect();
        return Array.from(p.querySelectorAll('.arail')).map(r=>({
          day: r.querySelector('b').textContent,
          gap: Math.round(r.getBoundingClientRect().top - box.top),
          color: getComputedStyle(r.querySelector('b')).color}));
      })""")
    print("RAIL-COLORS-TOP:", top_colors[0], "|", top_colors[1])
    # 明细页：滚到底，验证底栏和悬浮 ＋ 不跟着内容滚（曾经跟着滚）
    page.goto(SRC.as_uri() + "#list")
    page.wait_for_timeout(700)
    page.evaluate("()=>{document.querySelectorAll('.phone .scroll').forEach(e=>{e.scrollTop=9999})}")
    page.wait_for_timeout(400)
    page.screenshot(path=str(OUT / "list-scroll.png"), full_page=True)
    print("OK list-scroll", (OUT / "list-scroll.png").stat().st_size)
    fixed = page.evaluate("""()=>Array.from(document.querySelectorAll('.phone')).map(p=>{
        const scr = p.querySelector('.screen').getBoundingClientRect();
        const tb = p.querySelector('.tabbar').getBoundingClientRect();
        const fb = p.querySelector('.fab').getBoundingClientRect();
        return {tabBarFromScreenBottom: Math.round(scr.bottom - tb.bottom),
                fabFromScreenBottom: Math.round(scr.bottom - fb.bottom)};
      })""")
    print("CHROME-FIXED:", fixed)
    # 单机放大（点第一台手机）
    page.goto(SRC.as_uri() + "#add")
    page.wait_for_timeout(600)
    try:
        page.click(".phone .bezel", timeout=5000)
        page.wait_for_timeout(700)
        page.screenshot(path=str(OUT / "add-focus.png"), full_page=True)
        print("OK add-focus", (OUT / "add-focus.png").stat().st_size)
    except Exception as exc:
        print("focus shot skipped:", type(exc).__name__)
    # 宽度读数：1440 视口下有没有横向溢出
    page.goto(SRC.as_uri() + "#list")
    page.wait_for_timeout(500)
    info = page.evaluate("()=>({sw:document.documentElement.scrollWidth,cw:document.documentElement.clientWidth,"
                         "sh:document.documentElement.scrollHeight,phones:document.querySelectorAll('.phone').length,"
                         "rows:document.querySelectorAll('.row').length})")
    print("LAYOUT:", info)
    browser.close()

print("CONSOLE:", errors if errors else "clean")
