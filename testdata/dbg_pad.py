#!/usr/bin/env python3
# -*- coding: utf-8 -*-
import re, subprocess, time, xml.etree.ElementTree as ET
ADB = "D:/Tool/AndroidDev/sdk/platform-tools/adb.exe"
def sh(*a):
    return subprocess.run([ADB]+list(a), capture_output=True).stdout.decode("utf-8","ignore")
def dump():
    sh("shell","rm","-f","/sdcard/ui.xml"); sh("shell","uiautomator","dump","/sdcard/ui.xml")
    return sh("shell","cat","/sdcard/ui.xml")
def nodes(x):
    out=[]
    try: root=ET.fromstring(x)
    except Exception: return out
    for n in root.iter("node"):
        t=n.get("text") or ""; cl=n.get("clickable"); b=n.get("bounds")
        m=re.findall(r"-?\d+", b or "")
        if len(m)==4: out.append((t,cl,tuple(map(int,m))))
    return out
sh("shell","am","force-stop","com.jizhang.app"); time.sleep(1)
sh("shell","am","start","-n","com.jizhang.app/.MainActivity"); time.sleep(5)
x=dump()
fab=[b for t,c,b in nodes(x) if t=="＋"]
print("FAB bounds:", fab)
if fab:
    sh("shell","input","tap",str((fab[0][0]+fab[0][2])//2),str((fab[0][1]+fab[0][3])//2)); time.sleep(2)
x=dump()
print("--- 弹层里的可点节点（前 30 个）---")
for t,c,b in nodes(x):
    if c=="true": print(repr(t), b)
print("--- 金额节点候选 ---")
for t,c,b in nodes(x):
    if t and (re.match(r"^[\d.]+$", t) or "0.00" in t): print(repr(t), b, "clickable=",c)
k6=[b for t,c,b in nodes(x) if t=="6"]
print("键 6 bounds:", k6)
if k6:
    sh("shell","input","tap",str((k6[0][0]+k6[0][2])//2),str((k6[0][1]+k6[0][3])//2)); time.sleep(1.5)
    x2=dump()
    print("--- 点 6 之后的金额候选 ---")
    for t,c,b in nodes(x2):
        if t and re.match(r"^[\d.]+$", t): print(repr(t), b)
    open("D:/Tool/Object/Hermes_temp/uitest/dbg.xml","w",encoding="utf-8").write(x2)
