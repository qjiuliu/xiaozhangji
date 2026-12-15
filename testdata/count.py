import sys, re, json
raw = open(sys.argv[1], encoding='utf-8', errors='replace').read()
m = re.search(r'name="records">(.*?)</string>', raw, re.S)
if not m:
    print(0)
    sys.exit()
s = m.group(1).replace('&quot;', '"').replace('&amp;', '&').replace('&lt;', '<').replace('&gt;', '>')
try:
    print(len(json.loads(s)))
except Exception:
    print(-1)
