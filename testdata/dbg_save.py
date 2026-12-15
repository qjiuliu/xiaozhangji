#!/usr/bin/env python3
# -*- coding: utf-8 -*-
import re, subprocess, time, xml.etree.ElementTree as ET
ADB = "D:/Tool/AndroidDev/sdk/platform-tools/adb.exe"
def sh(*a): return subprocess.run([ADB]+list(a), capture_output=True).stdout.decode("utf-8","ignore")
def dump():
    sh("shell","rm","-f","/sdcard/ui.xml"); sh("shell","uiautomator","dump","/sdcard/ui.xml")
    return sh("shell","cat","/sdcard/ui.xml")
def nodes(x):
    try: root=ET.fromstring(x)
    except Exception: return []
    out=[]
    for n in root.iter("node"):
        m=re.findall(r"-?\d+", n.get("bounds") or "")
        if len(m)==4: out.append((n.get("text") or "", tuple(map(int,m))))
    return out
def center(b): return ((b[0]+b[2])//2, (b[1]+b[3])//2)
def tap(b):
    x,y=center(b); sh("shell","input","tap",str(x),str(y))
def find(x,pat,exact=True):
    for t,b in nodes(x):
        if (t==pat if exact else pat in t): return b
    return None
def txt(x): return " | ".join(t for t,b in nodes(x) if t)
def shot(n):
    open("D:/Tool/Object/Hermes_temp/uitest/"+n+".png","wb").write(
        subprocess.run([ADB,"exec-out","screencap","-p"],capture_output=True).stdout)

sh("shell","am","force-stop","com.jizhang.app"); time.sleep(1.5)
sh("shell","am","start","-n","com.jizhang.app/.MainActivity"); time.sleep(5)
x=dump(); print("启动:", txt(x)[:80])
c=re.search(r"共\s*(\d+)\s*笔", txt(x)); print("启动笔数:", c.group(1) if c else None)

tap(find(x,"＋")); time.sleep(2)
x=dump(); print("弹层:", txt(x)[:60])
for k in ["6","6",".","5"]:
    b=find(x,k,True)
    if b: tap(b)
    time.sleep(0.9)
x=dump()
amt=[t for t,b in nodes(x) if re.match(r"^[\d.]+$",t or "") and b[1]<1400]
print("金额:", amt)
b=find(x,"保存"); print("保存按钮:", b)
if b:
    tap(b); time.sleep(3)
    x=dump(); print("保存后:", txt(x)[:90])
    c=re.search(r"共\s*(\d+)\s*笔", txt(x)); print("保存后笔数:", c.group(1) if c else None)
    shot("dbg_after_save")
# 统计
b=find(dump(),"统计")
print("统计 tab:", b)
if b:
    tap(b); time.sleep(2.5)
    x=dump(); print("统计后:", txt(x)[:120]); shot("dbg_stats")
print("--- 近期异常 ---")
log=sh("logcat","-d","-t","250")
print("\n".join(l for l in log.splitlines() if "Exception" in l or "FATAL" in l or "jizhang" in l and "E " in l)[:800])
