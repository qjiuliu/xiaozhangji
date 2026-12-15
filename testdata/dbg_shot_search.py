import re, subprocess, time, xml.etree.ElementTree as ET
ADB = "D:/Tool/AndroidDev/sdk/platform-tools/adb.exe"
def sh(*a): return subprocess.run([ADB]+list(a), capture_output=True).stdout.decode("utf-8","ignore")
def dump():
    for _ in range(5):
        sh("shell","rm","-f","/sdcard/ui.xml"); sh("shell","uiautomator","dump","/sdcard/ui.xml")
        o = sh("shell","cat","/sdcard/ui.xml")
        if o.strip().startswith("<"):
            try:
                if len(list(ET.fromstring(o).iter("node"))) > 5: return o
            except Exception: pass
        time.sleep(1)
    return o
def nodes(x):
    try: r = ET.fromstring(x)
    except Exception: return []
    out=[]
    for n in r.iter("node"):
        m = re.findall(r"-?\d+", n.get("bounds") or "")
        if len(m)==4: out.append((n.get("text") or "", tuple(map(int,m))))
    return out
sh("shell","am","force-stop","com.jizhang.app"); time.sleep(1.2)
sh("shell","am","start","-n","com.jizhang.app/.MainActivity"); time.sleep(6)
b = None
for t,bb in nodes(dump()):
    if t == "搜索": b = bb; break
if b:
    sh("shell","input","tap",str((b[0]+b[2])//2),str((b[1]+b[3])//2)); time.sleep(2.5)
open("D:/Tool/Object/Hermes_temp/search_final.png","wb").write(
    subprocess.run([ADB,"exec-out","screencap","-p"],capture_output=True).stdout)
print("截图完成 search_final.png")
sh("shell","input","keyevent","4")
