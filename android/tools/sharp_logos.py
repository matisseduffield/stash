"""Draws Stash's logos three times as large, for a phone's screen. Which logo is which, and how each looks, is Stash's own: of all the
drawings its make_icons.py knows for a name, the one that looks most like the packed small one is taken, and a small one without a match stays small.
Usage: sharp_logos.py <stash source> <out.bin> <part> <parts> <dashboard-icons> <unpacked logos> <twofactorauth> <simple-icons>...   then: sharp_logos.py join <out.bin> <parts>"""
import base64, io, os, struct, sys
import numpy as np
from PIL import Image

def join(out, parts):
    all_ = {}
    for n in range(parts):
        data = open(f"{out}.{n}", "rb").read(); at = 0
        while at < len(data):
            i, long = struct.unpack_from("<II", data, at); all_[i] = data[at + 8:at + 8 + long]; at += 8 + long
    count = max(all_) + 1; head = bytearray(struct.pack("<I", count)); body = bytearray(); start = 4 + 8 * count
    for i in range(count):
        head += struct.pack("<II", start + len(body) if all_[i] else 0, len(all_[i])); body += all_[i]
    open(out, "wb").write(head + body)
    print(count, "logos,", sum(1 for v in all_.values() if v), "sharp,", (len(head) + len(body)) // 1024, "KB")

if sys.argv[1] == "join":
    join(sys.argv[2], int(sys.argv[3])); sys.exit()

stash, out, part, parts = sys.argv[1], sys.argv[2], int(sys.argv[3]), int(sys.argv[4])
sys.path.insert(0, stash + "/tests")
code = open(stash + "/tests/make_icons.py").read()
code = code[:code.index("keys = sorted(svgs)")].replace("SIZE = 52", "SIZE = 156")
scope = {"__file__": stash + "/tests/make_icons.py", "__name__": "make_icons"}
sys.argv = ["make_icons.py", sys.argv[5], sys.argv[6], sys.argv[7], "", *sys.argv[8:]]
exec(compile(code, "make_icons.py", "exec"), scope)
svgs, others, fit, light = scope["svgs"], scope["others"], scope["fit"], scope["light"]
darks = scope["too_dark"]()
blob = open(stash + "/assets/logos.bin", "rb").read()
logos = [(i, *line.split(" ")[:3]) for i, line in enumerate(open(stash + "/assets/logos.txt").read().splitlines())]
mine = [(i, int(a), int(b), name.lstrip("~=")) for i, a, b, name in logos if i % parts == part]
wanted = {i: [k for k in [name, name + "|"] + [f"{name}|{n}" for n in range(len(others.get(name, [])))] if k in svgs] for i, _, _, name in mine}
keys = sorted({k for some in wanted.values() for k in some}); drawn = {}
T, G, per = 312, 320, 100
from playwright.sync_api import sync_playwright
with sync_playwright() as p:
    page = p.chromium.launch(executable_path=os.environ["CHROME"], args=["--no-sandbox"]).new_page(viewport=dict(width=10 * G, height=10 * G))
    for start in range(0, len(keys), per):
        some = keys[start:start + per]
        page.set_content(f"<style>*{{margin:0}}body{{background:transparent}}div{{position:absolute;width:{T}px;height:{T}px}}img{{width:100%;height:100%;object-fit:contain}}</style>" + "".join(
            f'<div style="left:{n % 10 * G}px;top:{n // 10 * G}px"><img src="data:image/svg+xml;base64,{base64.b64encode(svgs[k].encode()).decode()}" onerror="this.remove()"></div>' for n, k in enumerate(some)))
        page.evaluate("Promise.all([...document.images].map(i=>i.decode().catch(()=>0)))")
        sheet = Image.open(io.BytesIO(page.screenshot(omit_background=True, timeout=120000))).convert("RGBA")
        for n, k in enumerate(some):
            x, y = n % 10 * G, n // 10 * G
            drawn[k] = sheet.crop((x, y, x + T, y + T))
premul = lambda im: np.asarray(im.convert("RGBa")).astype(float)
with open(f"{out}.{part}", "wb") as f:
    kept = 0
    for i, at, long, name in mine:
        small = premul(Image.open(io.BytesIO(blob[at:at + long])).convert("RGBA")); best, far = None, 1e9
        for k in wanted[i]:
            im = fit(drawn[k], 3.6)
            if im is None: continue
            for one in [im] + ([light(im, darks[name])] if name in darks else []):
                d = np.abs(premul(one.convert("RGBa").resize((52, 52), Image.LANCZOS).convert("RGBA")) - small).mean()
                if d < far: best, far = one, d
        data = b""
        if best is not None and far < 9:
            b = io.BytesIO(); best.save(b, "WEBP", quality=84, alpha_quality=90, method=4); data = b.getvalue(); kept += 1
        f.write(struct.pack("<II", i, len(data)) + data)
print(part, kept, "of", len(mine))
