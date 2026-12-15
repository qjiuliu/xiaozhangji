#!/bin/bash
# 记账本 App 验收小工具（模拟器 adb 封装）
# 用法： source jz.sh   然后 dump / tap <x> <y> / shot xxx.png / jlog / startapp
export SDK="D:/Tool/AndroidDev/sdk"
export ADB="$SDK/platform-tools/adb.exe"
export PY="C:/Users/31621/AppData/Local/Programs/Python/Python313/python.exe"   # 本机真 Python（Store 的 python 是 stub）
export PARSE="D:/Tool/Hermes Agent CN Desktop/data/hermes-home/profiles/work/skills/software-development/android-app-development/scripts/parse_ui.py"
export T="${T:-D:/Tool/AndroidDev/jztest}"
mkdir -p "$T"

# 导出当前界面上所有 text 的中心坐标（依赖 parse_ui.py）
dump() {
  $ADB shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1
  $ADB pull /sdcard/ui.xml "$T/ui.xml" >/dev/null 2>&1
  "$PY" "$PARSE" "$T/ui.xml"
}
tap() { $ADB shell input tap "$1" "$2"; sleep "${3:-1.5}"; }
shot() { $ADB exec-out screencap -p > "$T/$1"; echo "shot: $T/$1 $(stat -c%s "$T/$1") bytes"; }
jlog() { $ADB logcat -d -s JZPERF:D | tail -"${1:-8}"; }
startapp() { $ADB shell am force-stop com.jizhang.app; $ADB shell am start -n com.jizhang.app/.MainActivity >/dev/null 2>&1; sleep 3; }
