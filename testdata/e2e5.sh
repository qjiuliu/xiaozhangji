#!/bin/bash
# 端到端验收 C：图片在「覆盖恢复」后还在不在（回归 H1：覆盖恢复=丢图）
# 手法：绕过相册，直接往 App 私有目录塞一张图 + 一条引用它的记录
cd "$(dirname "$0")" && source ./jz.sh
HERE="$(cd "$(dirname "$0")" && pwd -W)"     # 给原生 Windows python 用，必须转成 D:/ 形式
APK="D:/Tool/Object/JiZhangApp/app/build/outputs/apk/debug/app-debug.apk"
coord() { sed -n 's/.*center=(\([0-9]*\),\([0-9]*\)).*/\1 \2/p'; }
cnt() { $ADB shell run-as com.jizhang.app cat shared_prefs/jizhang.xml > "$T/prefs.xml" 2>/dev/null; "$PY" "$HERE/count.py" "$T/prefs.xml"; }
chk() { if [ "$2" = "$3" ]; then echo "  [OK] $1: $2"; else echo "  [FAIL] $1: 实际=$2 期望=$3"; fi; }
imgcnt() { $ADB shell "run-as com.jizhang.app ls files/images" 2>/dev/null | tr -d '\r' | grep -c . ; }
has() { $ADB shell "run-as com.jizhang.app ls files/images" 2>/dev/null | tr -d '\r' | grep -qx "$1" && echo yes || echo no; }

echo "### 0) 造「一张图 + 一条引用它的记录」"
$ADB install -r "$APK" 2>&1 | tail -1
$ADB shell am force-stop com.jizhang.app
BEFORE=$(cnt)
echo "  注入前记录数: $BEFORE"
printf 'FAKE-JPEG-CONTENT-1234567890' > "$T/fake.jpg"
$ADB shell "run-as com.jizhang.app mkdir -p files/images"
# 图片内容也走 stdin：App uid 没有存储权限，读不到 /sdcard 上的文件
$ADB shell "run-as com.jizhang.app sh -c 'cat > files/images/img_test.jpg'" < "$T/fake.jpg"
$ADB shell "run-as com.jizhang.app sh -c 'cat > files/images/img_stray.jpg'" < "$T/fake.jpg"
$ADB shell run-as com.jizhang.app cat shared_prefs/jizhang.xml > "$T/prefs_in.xml"
"$PY" "$HERE/addimg.py" "$T/prefs_in.xml" "$T/prefs_out.xml"
# 用 stdin 灌进去：/sdcard 上的文件 App uid 读不到（无存储权限），cat > 会把 prefs 清空
$ADB shell "run-as com.jizhang.app sh -c 'cat > shared_prefs/jizhang.xml'" < "$T/prefs_out.xml"
$ADB shell run-as com.jizhang.app cat shared_prefs/jizhang.xml > "$T/prefs_check.xml"
echo "  注入后 prefs 记录数: $("$PY" "$HERE/count.py" "$T/prefs_check.xml")"
startapp
EXPECT=$((BEFORE + 1))
chk "注入后记录数" "$(cnt)" "$EXPECT"
chk "img_test.jpg 存在" "$(has img_test.jpg)" "yes"
chk "本机图片文件数" "$(imgcnt)" "2"

echo "### 1) 导出 zip 并检查里面有没有图片"
tap 972 849 2; tap 540 1088 4
dump > "$T/s.txt"; S=$(grep -E "^SAVE" "$T/s.txt" | head -1 | coord); tap $S 6
$ADB shell ls /sdcard/Download/ | tr -d '\r' | grep -E "记账本备份.*zip" | tail -1
Z=$($ADB shell ls /sdcard/Download/ | tr -d '\r' | grep -E "记账本备份.*zip" | tail -1)
$ADB pull "/sdcard/Download/$Z" "$T/backup2.zip" >/dev/null 2>&1
"$PY" -c "
import zipfile,sys
z=zipfile.ZipFile(r'$T/backup2.zip')
names=z.namelist()
print('  zip 内容:', names)
print('  [%s] 含 images/img_test.jpg' % ('OK' if 'images/img_test.jpg' in names else 'FAIL'))
print('  [%s] 不含 stray' % ('OK' if 'images/img_stray.jpg' not in names else 'FAIL'))
print('  info.txt:', z.read('info.txt').decode('utf-8').replace(chr(10),' | '))
"

echo "### 2) 弄丢 / 弄脏本机图片，再用备份「覆盖」恢复"
$ADB shell "run-as com.jizhang.app sh -c 'rm -f files/images/img_test.jpg'"
chk "删掉图后 img_test.jpg" "$(has img_test.jpg)" "no"
chk "img_stray.jpg 仍在" "$(has img_stray.jpg)" "yes"
tap 972 849 2; tap 540 1408 3
dump > "$T/p.txt"; C=$(grep -E "记账本备份.*zip" "$T/p.txt" | head -1 | coord); echo "  选中备份 @ $C"; tap $C 6
dump > "$T/r.txt"; grep -E "合并|覆盖|发现备份" "$T/r.txt" | head -3
O=$(grep -E "^覆盖" "$T/r.txt" | head -1 | coord); echo "  覆盖 @ $O"; tap $O 8
chk "覆盖后记录数" "$(cnt)" "$EXPECT"
chk "覆盖后 img_test.jpg 回来了（H1 回归）" "$(has img_test.jpg)" "yes"
chk "覆盖后 stray 被清掉" "$(has img_stray.jpg)" "no"
jlog 4
