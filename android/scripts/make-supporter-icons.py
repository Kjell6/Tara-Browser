#!/usr/bin/env python3
"""Builds the Android supporter icon files from the iOS icon artwork.

Run from anywhere after adding, changing or removing an icon:

    python3 android/scripts/make-supporter-icons.py

Reads ios/AppIcons/<Name>.icon/Assets/Art(-dark).png for the launcher icons
and ios/ZenCompanion/Supporter/IconPreviews.xcassets for the carousel
pictures, and writes:

  app/src/main/res/drawable-nodpi/icon_preview_<id>.webp
  app/src/main/res/drawable-night-nodpi/icon_preview_<id>.webp
  app/src/main/res/drawable-xxxhdpi/ic_launcher_<id>_foreground.png
  app/src/main/res/drawable-night-xxxhdpi/ic_launcher_<id>_foreground.png
  app/src/main/res/mipmap-anydpi-v26/ic_launcher_<id>.xml
  app/src/main/res/values/supporter_icon_colors.xml
  app/src/main/res/values-night/supporter_icon_colors.xml

The classic icon stays the existing adaptive icon and is not generated here.
"""

from pathlib import Path

from PIL import Image

ROOT = Path(__file__).resolve().parents[2]
IOS_ICONS = ROOT / "ios" / "AppIcons"
IOS_PREVIEWS = ROOT / "ios" / "ZenCompanion" / "Supporter" / "IconPreviews.xcassets"
RES = ROOT / "android" / "app" / "src" / "main" / "res"

# Android choice id -> iOS icon bundle / preview name. Keep in step with
# AppIconChoice.extras (the catalog test fails when they disagree).
EXTRAS = [
    ("halftone", "AppIconHalftone"),
    ("plain", "AppIconPlain"),
    ("ascii", "AppIconASCII"),
    ("embossed", "AppIconEmbossed"),
    ("spray", "AppIconSpray"),
    ("fluted", "AppIconFluted"),
    ("glow", "AppIconGlow"),
    ("pixel", "AppIconPixel"),
]
CLASSIC_PREVIEW = "AppIconDefault"

PREVIEW_SIZE = 512
FOREGROUND_SIZE = 432  # 108dp at xxxhdpi
ART_SIZE = 288  # the visible 72dp square inside the adaptive layer


def export_preview(bundle_name: str, choice_id: str, night: bool) -> None:
    source = IOS_PREVIEWS / f"{bundle_name}.imageset" / "preview-dark.png"
    if not night:
        source = IOS_PREVIEWS / f"{bundle_name}.imageset" / "preview.png"
    folder = RES / ("drawable-night-nodpi" if night else "drawable-nodpi")
    folder.mkdir(parents=True, exist_ok=True)
    image = Image.open(source).convert("RGBA").resize((PREVIEW_SIZE, PREVIEW_SIZE), Image.LANCZOS)
    image.save(folder / f"icon_preview_{choice_id}.webp", "WEBP", quality=90, method=6)


def edge_color(image: Image.Image) -> tuple[int, int, int]:
    rgb = image.convert("RGB")
    width, height = rgb.size
    band = 4
    samples = []
    for x in range(0, width, 8):
        for y in list(range(0, band)) + list(range(height - band, height)):
            samples.append(rgb.getpixel((x, y)))
    for y in range(0, height, 8):
        for x in list(range(0, band)) + list(range(width - band, width)):
            samples.append(rgb.getpixel((x, y)))
    count = len(samples)
    return tuple(sum(color[channel] for color in samples) // count for channel in range(3))


def hex_color(rgb: tuple[int, int, int]) -> str:
    return "#{:02X}{:02X}{:02X}".format(*rgb)


def export_foreground(art_source: Path, destination: Path) -> None:
    destination.parent.mkdir(parents=True, exist_ok=True)
    canvas = Image.new("RGBA", (FOREGROUND_SIZE, FOREGROUND_SIZE), (0, 0, 0, 0))
    art = Image.open(art_source).convert("RGBA").resize((ART_SIZE, ART_SIZE), Image.LANCZOS)
    offset = (FOREGROUND_SIZE - ART_SIZE) // 2
    canvas.paste(art, (offset, offset))
    canvas.save(destination, optimize=True)


def adaptive_icon_xml(choice_id: str) -> str:
    return f"""<?xml version="1.0" encoding="utf-8"?>
<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">
    <background android:drawable="@color/ic_launcher_{choice_id}_background" />
    <foreground android:drawable="@drawable/ic_launcher_{choice_id}_foreground" />
</adaptive-icon>
"""


def main() -> None:
    export_preview(CLASSIC_PREVIEW, "classic", night=False)
    export_preview(CLASSIC_PREVIEW, "classic", night=True)

    light_colors = []
    night_colors = []
    for choice_id, bundle_name in EXTRAS:
        export_preview(bundle_name, choice_id, night=False)
        export_preview(bundle_name, choice_id, night=True)

        assets = IOS_ICONS / f"{bundle_name}.icon" / "Assets"
        art = assets / "Art.png"
        export_foreground(art, RES / "drawable-xxxhdpi" / f"ic_launcher_{choice_id}_foreground.png")
        light_colors.append((choice_id, edge_color(Image.open(art))))

        art_dark = assets / "Art-dark.png"
        night_foreground = RES / "drawable-night-xxxhdpi" / f"ic_launcher_{choice_id}_foreground.png"
        if art_dark.exists():
            export_foreground(art_dark, night_foreground)
            night_colors.append((choice_id, edge_color(Image.open(art_dark))))
        else:
            night_foreground.unlink(missing_ok=True)

        adaptive = RES / "mipmap-anydpi-v26" / f"ic_launcher_{choice_id}.xml"
        adaptive.parent.mkdir(parents=True, exist_ok=True)
        adaptive.write_text(adaptive_icon_xml(choice_id), encoding="utf-8")
        print(f"Icon {choice_id} ({bundle_name})")

    def colors_xml(entries: list[tuple[str, tuple[int, int, int]]]) -> str:
        lines = [
            '<?xml version="1.0" encoding="utf-8"?>',
            "<!-- Generated by scripts/make-supporter-icons.py. -->",
            "<resources>",
        ]
        for choice_id, rgb in entries:
            lines.append(f'    <color name="ic_launcher_{choice_id}_background">{hex_color(rgb)}</color>')
        lines.append("</resources>")
        return "\n".join(lines) + "\n"

    (RES / "values" / "supporter_icon_colors.xml").write_text(colors_xml(light_colors), encoding="utf-8")
    night_dir = RES / "values-night"
    night_dir.mkdir(parents=True, exist_ok=True)
    (night_dir / "supporter_icon_colors.xml").write_text(colors_xml(night_colors), encoding="utf-8")


if __name__ == "__main__":
    main()
