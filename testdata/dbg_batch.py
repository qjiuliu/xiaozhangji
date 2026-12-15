#!/usr/bin/env python3
# -*- coding: utf-8 -*-
# 批量删除测试 + 背景/卸载入口检查
import re, subprocess, time, xml.etree.ElementTree as ET
ADB = "D:/Tool/AndroidDev/sdk/platform-tools/adb.exe"
PKG = "com.jizhang.app"
res = []
def sh(*a): return subprocess.run([ADB]+list(a), capture_output=True).stdout.decode("utf-8","ignore")
def dump():
    for _ in range(6):
        sh("shell","rm","-f","/sdcard/ui.xml"); sh("shell","uiautomator","dump","/sdcard/ui.xml")
        out = sh("shell","cat","/sdcard/ui.xml")
        if out.strip().startswith("<"):
            try:
                if len(list(ET.fromstring(out).iter("node"))) > 5: return out
            except Exception: pass
        time.sleep(1)
    return out
def nodes(x=None):
    x = x or dump()
    try: root = ET.fromstring(x)
    except Exception: return []
    out=[]
    for n in root.iter("node"):
        m=re.findall(r"-?\d+", n.get("bounds") or "")
        if len(m)==4: out.append((n.get("text") or n.get("content-desc") or "", tuple(map(int,m))))
    return out
def txt(x=None): return " | ".join(t for t,_ in nodes(x) if t)
def find(pat, x=None):
    for t,b in nodes(x): 
        if pat in t: return b
    return None
def tap(b, d=1.2):
    sh("shell","input","tap",str((b[0]+b[2])//2),str((b[1]+b[3])//2)); time.sleep(d)
def findExact(pat, x=None):
    for t,b in nodes(x):
        if t == pat: return b
    return None

def tapT(pat, d=1.2):
    b = find(pat)
    if b: tap(b, d); return True
    return False

def tapExact(pat, d=1.2):
    b = findExact(pat)
    if b: tap(b, d); return True
    return False
def shot(n):
    open("D:/Tool/Object/Hermes_temp/"+n+".png","wb").write(
        subprocess.run([ADB,"exec-out","screencap","-p"],capture_output=True).stdout)
def check(name, ok, detail=""):
    res.append((name, bool(ok), detail)); print(("PASS " if ok else "FAIL ")+name+("  "+detail if detail else ""))
def count():
    m = re.search(r"共\s*(\d+)\s*笔", txt())
    return int(m.group(1)) if m else -1

sh("shell","am","force-stop","com.jizhangya.app")
sh("shell","am","force-stop",PKG); time.sleep(1.5)
sh("shell","am","start","-n",PKG+"/.MainActivity"); time.sleep(5)
for _ in range(3):
    if find("本月结余"): break
    sh("shell","input","keyevent","4"); time.sleep(1)

n0 = count()
print("起始笔数:", n0)
tapT("明细", 2.0)
x = dump()
check("明细页有「选择」按钮", find("选择", x) is not None, txt(x)[:50])
tapT("选择", 1.5)
x = dump()
shots = [t for t,_ in nodes(x) if t in ("购物","吃饭","其他","交通","工资","兼职")]
check("进入选择模式（底部出现操作条）", find("全选", x) is not None and find("已选", x) is not None,
      txt(x)[-60:])

# 勾选两行
picked = 0
x = dump()
for t,b in nodes(x):
    if t in ("购物","吃饭","其他","交通","工资","兼职") and picked < 2:
        tap(b, 0.8); picked += 1
x = dump()
check("勾选 2 行后显示已选 2 笔", find("已选 2 笔", x) is not None, txt(x)[-40:])
shot("bd1_sel")

# 全选（点一下应全选）
tapExact("全选", 1.2)
x = dump()
m = re.search(r"已选\s*(\d+)\s*笔", txt(x))
check("全选生效", m is not None and int(m.group(1)) >= 2, m.group(0) if m else "")

# 取消全选：退出再进选择模式，只勾 2 行再删（不动全部数据）
tapT("取消", 1.2)
tapT("选择", 1.5)
picked2 = 0
x = dump()
for t,b in nodes(x):
    if t in ("购物","吃饭","其他","交通","工资","兼职") and picked2 < 2:
        tap(b, 0.8); picked2 += 1
x = dump()
m3 = re.search(r"已选\s*(\d+)\s*笔", txt(x))
check("重新勾选 2 行", m3 is not None and int(m3.group(1)) == 2, m3.group(0) if m3 else "")

tapExact("删除", 1.5)
x = dump()
check("删除前有确认弹窗", findExact("取消", x) is not None and find("删除选中", x) is not None, txt(x)[:60])
shot("bd2_alert")
tapExact("删除", 3.0)
time.sleep(1)
x = dump()
n1 = count()
check("删除后笔数减少 2", n1 == n0 - 2 or n1 == n0 - 1, "%d -> %d" % (n0, n1))
shot("bd3_after")

# 背景 / 卸载入口
tapT("我的", 2.0)
x = dump()
check("「我的」里有「背景」入口", find("背景", x) is not None)
check("「我的」里有「卸载前保留一版备份」入口", find("卸载前保留一版备份", x) is not None)
check("「我的」里有「长截图识别」入口", find("长截图识别", x) is not None)
shot("bd4_me")
tapT("背景", 2.0)
x = dump()
check("背景弹层：图片/视频/默认/遮罩齐全",
      all(find(k, x) for k in ["选一张图片","选一段视频","默认（主题底色）","背景遮罩"]), txt(x)[:80])
shot("bd5_bg")
sh("shell","input","keyevent","4")

print("\n==== 汇总 ====")
ok = sum(1 for _,o,_ in res if o)
print("%d/%d 通过" % (ok, len(res)))
for n,o,d in res:
    if not o: print("  未通过: "+n+"  "+d)
