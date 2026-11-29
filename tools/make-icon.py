"""Draws the TumPlanner app icon and writes every size the builds need. Run: python3 tools/make-icon.py"""
from pathlib import Path

from PIL import Image, ImageDraw

ROOT = Path(__file__).resolve().parent.parent
PRIMARY = (48, 112, 179, 255)  # TUM blue #3070B3, the seed of the app's colour scheme
HEADER = (211, 228, 255, 255)  # light tone of the same blue, as in the Android adaptive icon
ON_PRIMARY = (255, 255, 255, 255)
S = 1024  # drawn large, scaled down


def draw() -> Image.Image:
    img = Image.new("RGBA", (S, S), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    d.rounded_rectangle((0, 0, S - 1, S - 1), radius=230, fill=PRIMARY)
    # Calendar page with a binding strip and two rings.
    page = (232, 262, 792, 792)
    d.rounded_rectangle(page, radius=70, fill=ON_PRIMARY)
    d.rounded_rectangle((232, 262, 792, 392), radius=70, fill=HEADER)
    d.rectangle((232, 330, 792, 392), fill=HEADER)
    for x in (382, 642):
        d.rounded_rectangle((x - 26, 200, x + 26, 330), radius=26, fill=ON_PRIMARY)
        d.rounded_rectangle((x - 14, 212, x + 14, 318), radius=14, fill=PRIMARY)
    # Check mark.
    d.line([(370, 590), (475, 690), (665, 480)], fill=PRIMARY, width=70, joint="curve")
    for x, y in ((370, 590), (475, 690), (665, 480)):
        d.ellipse((x - 35, y - 35, x + 35, y + 35), fill=PRIMARY)
    return img


def main() -> None:
    icon = draw()
    out = ROOT / "composeApp" / "icons"
    out.mkdir(exist_ok=True)
    icon.resize((512, 512), Image.LANCZOS).save(out / "icon.png")
    icon.save(out / "icon.ico", sizes=[(16, 16), (24, 24), (32, 32), (48, 48), (64, 64), (128, 128), (256, 256)])
    icon.save(out / "icon.icns")
    res = ROOT / "composeApp" / "src" / "desktopMain" / "resources"
    res.mkdir(parents=True, exist_ok=True)
    icon.resize((256, 256), Image.LANCZOS).save(res / "icon.png")
    web = ROOT / "composeApp" / "src" / "wasmJsMain" / "resources"
    icon.resize((256, 256), Image.LANCZOS).save(web / "icon.png")
    # The installable web app (manifest.webmanifest) wants 192 and 512.
    icon.resize((192, 192), Image.LANCZOS).save(web / "icon-192.png")
    icon.resize((512, 512), Image.LANCZOS).save(web / "icon-512.png")
    for name, px in {"mdpi": 48, "hdpi": 72, "xhdpi": 96, "xxhdpi": 144, "xxxhdpi": 192}.items():
        d = ROOT / "androidApp" / "src" / "main" / "res" / f"mipmap-{name}"
        d.mkdir(parents=True, exist_ok=True)
        # Fallback only: Android 8+ uses the adaptive icon in mipmap-anydpi-v26 (with its themed layer).
        icon.resize((px, px), Image.LANCZOS).save(d / "ic_launcher.png")


if __name__ == "__main__":
    main()
