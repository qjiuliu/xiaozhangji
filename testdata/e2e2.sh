#!/bin/bash
# 端到端验收 A：清空 → 导入微信/支付宝账单 → 导出 zip/csv → 回灌 CSV 查重 → 删一笔 → zip 覆盖恢复
# 前置：模拟器已启动、/sdcard/Download 下有 testdata 生成的账单文件（make_bills.py + adb push）
cd "$(dirname "$0")" && source ./jz.sh
HERE="$(cd "$(dirname "$0")" && pwd -W)"
APK="D:/Tool/Object/JiZhangApp/app/build/outputs/apk/debug/app-debug.apk"
coord() { sed -n 's/.*center=(\([0-9]*\),\([0-9]*\)).*/\1 \2/p'; }
cnt() { $ADB shell run-as com.jizhang.app cat shared_prefs/jizhang.xml > "$T/prefs.xml" 2>/dev/null; "$PY" "$HERE/count.py" "$T/prefs.xml"; }
chk() { if [ "$2" = "$3" ]; then echo "  [OK] $1: $2"; else echo "  [FAIL] $1: 实际=$2 期望=$3"; fi; }
save() { dump > "$T/s.txt"; local s=$(grep -E "^SAVE" "$T/s.txt" | head -1 | coord); echo "  SAVE @ $s"; tap $s 5; }

# 打开文件选择器并选中指定名字的文件（Recent 找不到就切到 Downloads）
pick() {
  local want="$1" c d
  tap 972 849 2; tap 540 1408 3
  dump > "$T/p.txt"
  c=$(grep -E "$want" "$T/p.txt" | head -1 | coord)
  if [ -z "$c" ]; then
    tap 60 126 2
    dump > "$T/p.txt"
    d=$(grep -E "^Downloads " "$T/p.txt" | head -1 | coord)
    [ -n "$d" ] && tap $d 3
    dump > "$T/p.txt"
    c=$(grep -E "$want" "$T/p.txt" | head -1 | coord)
  fi
  if [ -n "$c" ]; then echo "  选中 $want @ $c"; tap $c 5; else echo "  [FAIL] 选择器里找不到 $want"; fi
}

echo "### 安装 + 清空数据"
$ADB shell 'rm -f /sdcard/Download/*.zip /sdcard/Download/记账本_*.csv'
$ADB install -r "$APK" 2>&1 | tail -1
$ADB shell am force-stop com.jizhang.app
$ADB shell pm clear com.jizhang.app
$ADB logcat -c
startapp
chk "清空后记录数" "$(cnt)" "0"

echo "### 1) 导入微信支付账单（UTF-8）"
pick "微信支付账单"
jlog 2
chk "微信账单后记录数" "$(cnt)" "11"

echo "### 2) 导入支付宝账单（GBK）"
pick "支付宝账单"
jlog 2
chk "支付宝账单后记录数" "$(cnt)" "17"

echo "### 3) 导出备份 zip"
tap 972 849 2; tap 540 1088 4; save

echo "### 4) 导出表格 csv"
tap 972 849 2; tap 540 1248 4; save
$ADB shell ls /sdcard/Download/ | grep -E "记账本"

echo "### 5) 把导出的 csv 再导入一次（查重，应新增 0）"
pick "记账本_.*csv"
jlog 3
chk "回灌 CSV 后记录数（应不变）" "$(cnt)" "17"

echo "### 6) 删掉一笔"
startapp
dump > "$T/d.txt"
H=$(grep -E "3月[0-9]+日" "$T/d.txt" | head -1 | coord | awk '{print $2}')
[ -n "$H" ] && tap 540 $((H + 140)) 2
dump > "$T/d.txt"; grep -E "删除这笔|编辑|入账信息" "$T/d.txt" | head -3
D=$(grep -E "删除这笔" "$T/d.txt" | head -1 | coord); echo "  删除按钮 @ $D"; tap $D 2
dump > "$T/d.txt"; K=$(grep -E "^删除 " "$T/d.txt" | head -1 | coord); echo "  确认 @ $K"; tap $K 3
chk "删除后记录数" "$(cnt)" "16"

echo "### 7) 从 zip 覆盖恢复"
tap 972 849 2; tap 540 1408 3
dump > "$T/p.txt"; C=$(grep -E "记账本备份.*zip" "$T/p.txt" | head -1 | coord); echo "  选中备份 @ $C"; tap $C 5
dump > "$T/r.txt"; grep -E "合并|覆盖|发现备份" "$T/r.txt" | head -3
O=$(grep -E "^覆盖" "$T/r.txt" | head -1 | coord); echo "  覆盖 @ $O"; tap $O 5
chk "覆盖恢复后记录数" "$(cnt)" "17"
jlog 3
echo "### 完成"
