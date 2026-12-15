# -*- coding: utf-8 -*-
"""诊断：页面里到底出了什么错"""
import pathlib
import sys

from playwright.sync_api import sync_playwright

SRC = pathlib.Path(sys.argv[1]).resolve()
with sync_playwright() as p:
    try:
        b = p.chromium.launch(channel="msedge")
    except Exception:
        b = p.chromium.launch(channel="chrome")
    page = b.new_page(viewport={"width": 1500, "height": 1000})
    msgs = []
    page.on("console", lambda m: msgs.append("%s: %s" % (m.type, m.text)))
    page.on("pageerror", lambda e: msgs.append("PAGEERROR: %s" % e))
    page.goto(SRC.as_uri() + "#list")
    page.wait_for_timeout(1200)
    print("console:", msgs)
    print("phones:", page.evaluate("()=>document.querySelectorAll('.phone').length"))
    print("bbox:", page.evaluate("()=>{const b=document.querySelector('.phone .bezel');const r=b.getBoundingClientRect();return [r.x,r.y,r.width,r.height]}"))
    try:
        page.click(".phone .bezel", timeout=4000)
        print("click OK -> focus class:", page.evaluate("()=>document.getElementById('stage').className"))
    except Exception as exc:
        print("click FAILED:", type(exc).__name__, str(exc).splitlines()[0])
    print("stage html len:", page.evaluate("()=>document.getElementById('stage').innerHTML.length"))
    print("tabs:", page.evaluate("()=>document.querySelectorAll('#tabs button').length"))
    b.close()
