"""Builds DROP's connected Play Store screenshots: one 6480x1920 panorama per language, sliced into six 1080x1920 PNGs.

1. Capture the app screens (Robolectric, real rendering):
   ./gradlew :app:testDebugUnitTest --tests 'app.drop.screens.StoreScreenshots*' -Dscreenshots=$PWD/build/store-raw
2. Compose them (needs Pillow, Node with Playwright and the Inter fonts):
   python3 store/compose.py build/store-raw store/screenshots [en] [tr]
"""
import subprocess
import sys
import tempfile
from pathlib import Path

from PIL import Image

RAW = Path(sys.argv[1]).resolve() if len(sys.argv) > 2 else Path("build/store-raw").resolve()
OUT = Path(sys.argv[2]).resolve() if len(sys.argv) > 2 else Path("store/screenshots").resolve()
W, H, N = 1080, 1920, 6

COPY = {
    "en": [
        ("Capture", "Catch it before<br>it's gone", "Notes, tasks, links and voice,<br>one tap away."),
        ("Write", "Write with<br>structure", "Headings, checklists and<br>links between notes."),
        ("Connect", "See how your<br>ideas connect", "Lay notes out on an<br>Idea Canvas and link them."),
        ("Scan", "Paper becomes<br>searchable", "Scan receipts and pages.<br>The text is read on your phone."),
        ("Rediscover", "Old notes<br>come back", "Pick a time and DROP<br>brings a note back to you."),
        ("Private", "Private stays<br>private", "An encrypted Vault. No account.<br>Everything stays on your phone."),
    ],
    "tr": [
        ("Yakala", "Aklına geleni<br>anında yakala", "Not, görev, bağlantı ve ses<br>tek dokunuş uzağında."),
        ("Yaz", "Düzenli<br>yaz", "Başlıklar, kontrol listeleri ve<br>notlar arası bağlantılar."),
        ("Bağla", "Fikirlerin nasıl<br>bağlandığını gör", "Notlarını Fikir Tuvali'ne<br>yerleştir ve birbirine bağla."),
        ("Tara", "Kâğıt<br>aranabilir olur", "Fiş ve sayfaları tara.<br>Metin telefonunda okunur."),
        ("Keşfet", "Eski notlar<br>geri gelir", "Bir zaman seç, DROP<br>notu sana geri getirsin."),
        ("Gizli", "Özel olan<br>özel kalır", "Şifreli Kasa. Hesap yok.<br>Her şey telefonunda kalır."),
    ],
}
SHOTS = ["1-home", "2-editor", "3-canvas", "4-scan", "5-resurface", "6-vault"]

ACCENT = "#C4F879"
BG = "#0D0F0D"

# Phone geometry inside each 1080-wide panel.
SCREEN_W = 640
SCREEN_H = round(SCREEN_W * 2673 / 1233)
BEZEL = 16
STATUS = 54
PHONE_W = SCREEN_W + 2 * BEZEL
PHONE_TOP = 560


def wave_path():
    """One continuous curve across all six panels. It crosses every seam at a node, low in the
    gaps between phones, and rises at the far ends."""
    pts = [(-80, 1500)]
    for k in range(1, N):
        pts.append((k * W, 1180 if k % 2 else 1640))
    pts.append((N * W + 80, 1420))
    d = f"M {pts[0][0]} {pts[0][1]}"
    for (x0, y0), (x1, y1) in zip(pts, pts[1:]):
        dx = (x1 - x0) * 0.5
        d += f" C {x0 + dx} {y0}, {x1 - dx} {y1}, {x1} {y1}"
    return d, pts[1:-1]


def html(lang):
    path, nodes = wave_path()
    panels = []
    for k, ((kicker, title, sub), shot) in enumerate(zip(COPY[lang], SHOTS)):
        x = k * W
        img = (RAW / lang / f"{shot}.png").as_uri()
        lift = 0 if k % 2 == 0 else 40
        brand = (
            f'<div class="brand"><svg width="46" height="46" viewBox="0 0 46 46"><rect width="46" height="46" rx="12" fill="#000"/>'
            f'<path d="M14 11h9.5c7.5 0 12.5 5 12.5 12s-5 12-12.5 12H14V11z" fill="{ACCENT}"/><path d="M19.5 16.5h4c4.2 0 6.8 2.7 6.8 6.5s-2.6 6.5-6.8 6.5h-4z" fill="#000"/></svg>'
            f"<span>DROP</span></div>"
            if k == 0
            else ""
        )
        panels.append(
            f"""
<div class="panel" style="left:{x}px">
  {brand}
  <div class="copy" style="top:{150 if k == 0 else 150}px">
    <div class="kicker">{kicker}</div>
    <h1>{title}</h1>
    <p>{sub}</p>
  </div>
  <div class="phone" style="top:{PHONE_TOP + lift}px">
    <div class="screen">
      <div class="status"><span>9:41</span><span class="icons"><i class="sig"></i><i class="wifi"></i><i class="bat"></i></span></div>
      <img src="{img}">
    </div>
  </div>
</div>"""
        )
    seam_glows = "".join(f'<div class="glow" style="left:{k * W - 520}px;top:{(1180 if k % 2 else 1640) - 520}px"></div>' for k in range(1, N))
    node_svg = "".join(
        f'<circle cx="{x}" cy="{y}" r="34" fill="{BG}" stroke="{ACCENT}" stroke-width="8"/><circle cx="{x}" cy="{y}" r="13" fill="{ACCENT}"/>' for x, y in nodes
    )
    return f"""<!doctype html><html><head><meta charset="utf-8"><style>
html,body{{margin:0;padding:0;background:{BG};}}
.stage{{position:relative;width:{N * W}px;height:{H}px;overflow:hidden;
  background:radial-gradient(1400px 900px at 10% 0%, #1a2216 0%, transparent 60%),
             radial-gradient(1600px 1000px at 55% 100%, #18200f 0%, transparent 60%),
             radial-gradient(1400px 900px at 95% 10%, #172014 0%, transparent 60%), {BG};
  font-family:'Inter Display','Inter',sans-serif;}}
.glow{{position:absolute;width:1040px;height:1040px;border-radius:50%;
  background:radial-gradient(circle, rgba(196,248,121,.16) 0%, rgba(196,248,121,.05) 38%, transparent 68%);}}
svg.wave{{position:absolute;left:0;top:0;}}
.panel{{position:absolute;top:0;width:{W}px;height:{H}px;}}
.brand{{position:absolute;left:96px;top:64px;display:flex;align-items:center;gap:16px;color:#F4F5EF;font-weight:800;font-size:34px;letter-spacing:.06em;}}
.copy{{position:absolute;left:96px;right:96px;}}
.kicker{{color:{ACCENT};font-weight:700;font-size:30px;letter-spacing:.14em;text-transform:uppercase;margin-bottom:22px;}}
h1{{margin:0;color:#F4F5EF;font-weight:800;font-size:88px;line-height:1.02;letter-spacing:-.025em;}}
p{{margin:26px 0 0;color:#A6AD9F;font-weight:500;font-size:34px;line-height:1.32;}}
.phone{{position:absolute;left:{(W - PHONE_W) // 2}px;width:{PHONE_W}px;padding:{BEZEL}px;box-sizing:border-box;
  background:linear-gradient(160deg,#3a4036,#1b1e1a 45%,#2c3129);border-radius:78px;
  box-shadow:0 60px 120px rgba(0,0,0,.55), 0 0 0 2px #444b40 inset, 0 0 90px rgba(196,248,121,.07);}}
.screen{{position:relative;width:{SCREEN_W}px;border-radius:62px;overflow:hidden;background:#151715;}}
.screen img{{display:block;width:{SCREEN_W}px;height:{SCREEN_H}px;}}
.status{{height:{STATUS}px;display:flex;align-items:center;justify-content:space-between;padding:0 44px 0 52px;color:#F4F5EF;font:600 24px 'Inter',sans-serif;}}
.status::after{{content:'';position:absolute;left:50%;top:14px;width:26px;height:26px;margin-left:-13px;border-radius:50%;background:#000;}}
.icons{{display:flex;gap:10px;align-items:center;}}
.icons i{{display:inline-block;background:#F4F5EF;}}
.sig{{width:22px;height:18px;clip-path:polygon(0 100%,100% 0,100% 100%);}}
.wifi{{width:24px;height:18px;clip-path:polygon(50% 100%,0 25%,20% 5%,50% 0,80% 5%,100% 25%);}}
.bat{{width:34px;height:17px;border-radius:4px;}}
</style></head><body><div class="stage">
{seam_glows}
<svg class="wave" width="{N * W}" height="{H}" viewBox="0 0 {N * W} {H}">
  <path d="{path}" fill="none" stroke="rgba(196,248,121,.10)" stroke-width="150" stroke-linecap="round"/>
  <path d="{path}" fill="none" stroke="{ACCENT}" stroke-width="9" stroke-linecap="round"/>
  {node_svg}
</svg>
{''.join(panels)}
</div></body></html>"""


def render(lang):
    out = OUT / lang
    out.mkdir(parents=True, exist_ok=True)
    work = Path(tempfile.mkdtemp())
    page = work / "panorama.html"
    page.write_text(html(lang), encoding="utf-8")
    png = work / "panorama.png"
    js = f"""
const {{ chromium }} = require('playwright');
(async () => {{
  const b = await chromium.launch();
  const p = await b.newPage({{ viewport: {{ width: {N * W}, height: {H} }}, deviceScaleFactor: 1 }});
  await p.goto('{page.as_uri()}');
  await p.waitForLoadState('networkidle');
  await p.evaluate(() => document.fonts.ready);
  await p.screenshot({{ path: '{png}', clip: {{ x: 0, y: 0, width: {N * W}, height: {H} }} }});
  await b.close();
}})();"""
    subprocess.run(["node", "-e", js], check=True)
    pano = Image.open(png).convert("RGB")
    for k in range(N):
        pano.crop((k * W, 0, (k + 1) * W, H)).save(out / f"{k + 1}.png", optimize=True)
    pano.resize((N * W // 4, H // 4), Image.LANCZOS).save(out / "preview.png")


if __name__ == "__main__":
    for lang in sys.argv[3:] or ["en", "tr"]:
        render(lang)
