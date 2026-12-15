# -*- coding: utf-8 -*-
"""往 App 的 prefs 里插一条「带图片」的记录（用于测覆盖恢复会不会丢图）"""
import sys
import re
import json
import html

src, dst = sys.argv[1], sys.argv[2]
raw = open(src, encoding='utf-8').read()
m = re.search(r'name="records">(.*?)</string>', raw, re.S)
s = html.unescape(m.group(1)) if m else '[]'
recs = json.loads(s) if s.strip() else []
recs.append({"a": 12.34, "y": 0, "c": 2, "n": "带图片的测试记录",
             "i": "img_test.jpg", "t": 1773187200000 + len(recs) * 60000})
newjson = json.dumps(recs, ensure_ascii=False, separators=(',', ':'))
esc = (newjson.replace('&', '&amp;').replace('<', '&lt;')
       .replace('>', '&gt;').replace('"', '&quot;'))
out = re.sub(r'(name="records">).*?(</string>)',
             lambda mm: mm.group(1) + esc + mm.group(2), raw, flags=re.S)
open(dst, 'w', encoding='utf-8', newline='').write(out)
print('records=%d' % len(recs))
