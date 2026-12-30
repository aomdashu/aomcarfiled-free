"""审计一个 APK 的 dex，找出所有高于指定 API 级别的引用（离线，基于 api-versions.xml）。"""
import struct, sys, zipfile, xml.etree.ElementTree as ET, collections, os

APK = sys.argv[1] if len(sys.argv) > 1 else 'app/build/outputs/apk/debug/app-debug.apk'
BASELINE = int(sys.argv[2]) if len(sys.argv) > 2 else 23
AV = r'C:/Users/AOMMASTER/WorkBuddy/2026-10-20-22-26-27/build_env/android-sdk/platforms/android-33/data/api-versions.xml'

# ---------- api-versions.xml ----------
cls_since = {}
meth_since = {}
root = ET.parse(AV).getroot()
for c in root:
    if c.tag != 'class':
        continue
    cn = c.get('name')
    since = int(c.get('since', '1'))
    cls_since[cn] = since
    d = meth_since.setdefault(cn, {})
    for m in c:
        if m.tag == 'method':
            d[m.get('name')] = int(m.get('since', since))
print(f'api-versions: {len(cls_since)} 类')

# ---------- dex ----------
z = zipfile.ZipFile(APK)
dexes = [n for n in z.namelist() if n.endswith('.dex')]

def u32(b, o): return struct.unpack_from('<I', b, o)[0]
def u16(b, o): return struct.unpack_from('<H', b, o)[0]

def read_uleb(b, o):
    r = s = 0
    while True:
        x = b[o]; o += 1
        r |= (x & 0x7f) << s
        if not (x & 0x80): return r, o
        s += 7

hits = collections.Counter()
unknown = collections.Counter()
scanned = 0

for dn in dexes:
    dex = z.read(dn)
    ss, so = u32(dex, 56), u32(dex, 60)
    ts, to = u32(dex, 64), u32(dex, 68)
    ps, po = u32(dex, 72), u32(dex, 76)
    ms, mo = u32(dex, 88), u32(dex, 92)

    strings = []
    for i in range(ss):
        off = u32(dex, so + i * 4)
        n, p = read_uleb(dex, off)
        strings.append(dex[p:p + n].decode('utf-8', 'replace'))
    types = [strings[u32(dex, to + i * 4)] for i in range(ts)]

    protos = []
    for i in range(ps):
        b = po + i * 12
        ret = types[u32(dex, b + 4)]
        par_off = u32(dex, b + 8)
        if par_off:
            n = u32(dex, par_off)
            pars = ''.join(types[u16(dex, par_off + 4 + k * 2)] for k in range(n))
        else:
            pars = ''
        protos.append(f'({pars}){ret}')

    for i in range(ms):
        b = mo + i * 8
        owner = types[u16(dex, b)]
        proto = protos[u16(dex, b + 2)]
        name = strings[u32(dex, b + 4)]
        scanned += 1
        if not (owner.startswith('Landroid/') or owner.startswith('Ljava/') or
                owner.startswith('Ljavax/') or owner.startswith('Lorg/')):
            continue
        cn = owner[1:-1]
        cs = cls_since.get(cn)
        key = name + proto
        if cs is not None and cs > BASELINE:
            hits[(cn, key, cs)] += 1
            continue
        md = meth_since.get(cn)
        if md is not None:
            m = md.get(key)
            if m is not None and m > BASELINE:
                hits[(cn, key, m)] += 1
        elif cs is None:
            unknown[(cn, key)] += 1

print(f'扫描 {scanned} 个方法引用，dex {dexes}\n')
print(f'=== 高于 API {BASELINE} 的引用：{len(hits)} 种 ===')
for (cn, key, lvl), n in sorted(hits.items(), key=lambda t: (-t[0][2], t[0][0])):
    print(f'  API {lvl:>2}  x{n}  {cn}->{key}')
if unknown:
    print(f'\n=== 无法在 api-versions 里定位（{len(unknown)} 种，可能是继承/非 SDK） ===')
    for (cn, key), n in sorted(unknown.items())[:25]:
        print(f'        x{n}  {cn}->{key}')
