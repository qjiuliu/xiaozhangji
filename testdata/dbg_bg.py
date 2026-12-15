#!/usr/bin/env python3
# -*- coding: utf-8 -*-
# 1) 直接触发系统卸载页看效果  2) 设置图片背景  3) 设置视频背景
import subprocess, time, io, os
ADB = "D:/Tool/AndroidDev/sdk/platform-tools/adb.exe"
PKG = "com.jizhang.app"
TMP = "D:/Tool/Object/Hermes_temp"
def sh(*a, t=120):
    return subprocess.run([ADB]+list(a), capture_output=True, timeout=t).stdout.decode("utf-8","ignore")
def shot(n):
    open(TMP+"/"+n+".png","wb").write(subprocess.run([ADB,"exec-out","screencap","-p"],capture_output=True).stdout)
def stop():
    sh("shell","am","force-stop",PKG); time.sleep(1.5)
def start(extra=None):
    args = ["shell","am","start","-n",PKG+"/.MainActivity"]
    if extra: args += extra
    sh(*args); time.sleep(6)

# ---- 1) 系统卸载页 ----
sh("shell","am","start","-a","android.intent.action.DELETE","-d","package:"+PKG)
time.sleep(3)
shot("sys_uninstall")
print("[1] 卸载页截图已存 sys_uninstall.png")
sh("shell","input","keyevent","4"); time.sleep(1)

# ---- 2) 图片背景 ----
stop()
sh("shell","run-as",PKG,"mkdir","-p","files/bg")
# 用最近的账单长图当壁纸（有内容，方便看出是自定义背景）
sh("push", TMP+"/bill_long.png", "/data/local/tmp/wall.png")
sh("shell","run-as",PKG,"cp","/data/local/tmp/wall.png","files/bg/bg.jpg")
# 改 prefs：保留 records，追加 bg_type / bg_file
xml = sh("shell","run-as",PKG,"cat","shared_prefs/jizhang.xml")
if "bg_type" not in xml:
    xml = xml.replace("</map>", '    <string name="bg_type">image</string>\n'
                              '    <string name="bg_file">bg.jpg</string>\n'
                              '    <int name="bg_dim" value="34" />\n</map>')
else:
    import re
    xml = re.sub(r'<string name="bg_type">[^<]*</string>', '<string name="bg_type">image</string>', xml)
    xml = re.sub(r'<string name="bg_file">[^<]*</string>', '<string name="bg_file">bg.jpg</string>', xml)
io.open(TMP+"/jizhang.xml","w",encoding="utf-8").write(xml)   # 原样写回，别再转义
sh("push", TMP+"/jizhang.xml", "/data/local/tmp/jizhang.xml")
sh("shell","run-as",PKG,"cp","/data/local/tmp/jizhang.xml","shared_prefs/jizhang.xml")
start()
shot("bg_image")
print("[2] 图片背景截图已存 bg_image.png")

# ---- 3) 视频背景 ----
stop()
sh("shell","screenrecord","--time-limit","3","--size","540x960","/data/local/tmp/bg.mp4", t=40)
time.sleep(1)
sh("shell","run-as",PKG,"cp","/data/local/tmp/bg.mp4","files/bg/bg.mp4")
xml = sh("shell","run-as",PKG,"cat","shared_prefs/jizhang.xml")
import re
xml = re.sub(r'<string name="bg_type">[^<]*</string>', '<string name="bg_type">video</string>', xml)
xml = re.sub(r'<string name="bg_file">[^<]*</string>', '<string name="bg_file">bg.mp4</string>', xml)
io.open(TMP+"/jizhang.xml","w",encoding="utf-8").write(xml)
sh("push", TMP+"/jizhang.xml", "/data/local/tmp/jizhang.xml")
sh("shell","run-as",PKG,"cp","/data/local/tmp/jizhang.xml","shared_prefs/jizhang.xml")
start()
shot("bg_video")
print("[3] 视频背景截图已存 bg_video.png")
print("日志里的视频错误:", [l for l in sh("logcat","-d").splitlines() if "bg video" in l][-3:])
