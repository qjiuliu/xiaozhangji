#!/bin/bash
# 端到端验收 B：翻回账单月份 → 删一笔（16）→ zip 覆盖恢复（17）
# 用于复验「覆盖恢复」与「切主题不丢月份」之外的月份浏览路径
cd "$(dirname "$0")" && source ./jz.sh
coord() { sed -n 's/.*center=(\([0-9]*\),\([0-9]*\)).*/\1 \2/p'; }
cnt() { $ADB shell run-as com.jizhang.app cat shared_prefs/jizhang.xml > "$T/prefs.xml" 2>/dev/null; "$PY" "$T/count.py" "$T/prefs.xml"; }
chk() { if [ "$2" = "$3" ]; then echo "  [OK] $1: $2"; else echo "  [FAIL] $1: 实际=$2 期望=$3"; fi; }

startapp
chk "起始记录数" "$(cnt)" "17"

echo "### 翻回到 2026年3月"
for i in 1 2 3 4 5 6 7 8 9 10 11 12; do
  dump > "$T/n.txt"
  if grep -q "2026年3月" "$T/n.txt"; then echo "  到 2026年3月（第 $i 次）"; break; fi
  tap 72 154 1
done
grep -E "2026年3月|本月结余|共 .* 笔" "$T/n.txt" | head -4

echo "### 点开第一条记录并删除"
H=$(grep -E "3月[0-9]+日" "$T/n.txt" | head -1 | coord | awk '{print $2}')
echo "  日期头 y=$H"
tap 540 $((H + 140)) 2
dump > "$T/d.txt"; grep -E "入账信息|删除这笔|编辑" "$T/d.txt" | head -4
D=$(grep -E "删除这笔" "$T/d.txt" | head -1 | coord); echo "  删除这笔 @ $D"; tap $D 2
dump > "$T/d.txt"; K=$(grep -E "^删除 " "$T/d.txt" | head -1 | coord); echo "  确认删除 @ $K"; tap $K 3
chk "删除后记录数" "$(cnt)" "16"

echo "### zip 覆盖恢复"
tap 972 849 2; tap 540 1408 3
dump > "$T/p.txt"; C=$(grep -E "记账本备份.*zip" "$T/p.txt" | head -1 | coord); echo "  备份 @ $C"; tap $C 5
dump > "$T/r.txt"; grep -E "合并|覆盖|发现备份" "$T/r.txt" | head -3
O=$(grep -E "^覆盖" "$T/r.txt" | head -1 | coord); echo "  覆盖 @ $O"; tap $O 5
chk "覆盖恢复后记录数" "$(cnt)" "17"
jlog 3
