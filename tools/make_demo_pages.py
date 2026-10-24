#!/usr/bin/env python3
"""Generate Yomi's built-in field guide.

The pages are original artwork drawn from primitives in this script. Nothing is
downloaded, traced, or copied from another reader. The output is committed under
app/src/main/assets/guide so a fresh install has something a person can read
before they own a single manga file.

Run from the repository root:

    python3 tools/make_demo_pages.py
"""
from __future__ import annotations

import math
import random
from pathlib import Path

from PIL import Image, ImageDraw, ImageFilter, ImageFont

W, H = 900, 1350
INK = (11, 12, 15)
INK_RAISED = (16, 19, 25)
INK_CONTAINER = (22, 26, 34)
EMBER = (255, 122, 69)
EMBER_DEEP = (194, 65, 12)
PAPER = (233, 234, 238)
PAPER_MUTED = (167, 171, 183)
LINE = (42, 47, 58)

AR_BOLD = "/system/fonts/NotoNaskhArabic-Bold.ttf"
AR_REG = "/system/fonts/NotoNaskhArabic-Regular.ttf"
EN_BOLD = "/usr/share/fonts/truetype/lato/Lato-Bold.ttf"
EN_REG = "/usr/share/fonts/truetype/lato/Lato-Regular.ttf"
MONO = "/usr/share/fonts/truetype/dejavu/DejaVuSansMono.ttf"

OUT = Path("app/src/main/assets/guide")
COVER = Path("app/src/main/assets/guide_cover.png")


def font(path: str, size: int) -> ImageFont.FreeTypeFont:
    return ImageFont.truetype(path, size)


def rtl(draw: ImageDraw.ImageDraw, xy, text, f, fill, anchor="ra", **kw):
    draw.text(xy, text, font=f, fill=fill, anchor=anchor, direction="rtl", language="ar", **kw)


def wrap_ar(draw, text, f, max_width):
    words = text.split()
    lines, current = [], ""
    for word in words:
        trial = word if not current else f"{current} {word}"
        box = draw.textbbox((0, 0), trial, font=f, direction="rtl", language="ar")
        if box[2] - box[0] <= max_width or not current:
            current = trial
        else:
            lines.append(current)
            current = word
    if current:
        lines.append(current)
    return lines


def wrap_en(draw, text, f, max_width):
    words = text.split()
    lines, current = [], ""
    for word in words:
        trial = word if not current else f"{current} {word}"
        if draw.textlength(trial, font=f) <= max_width or not current:
            current = trial
        else:
            lines.append(current)
            current = word
    if current:
        lines.append(current)
    return lines


def page_base(seed: int) -> Image.Image:
    rng = random.Random(seed)
    img = Image.new("RGB", (W, H), INK)
    d = ImageDraw.Draw(img)

    # One ember light that never sits in the same place twice, so the guide feels
    # hand-planned rather than stamped from a template.
    cx, cy = rng.randint(160, W - 160), rng.randint(120, 420)
    glow = Image.new("RGB", (W, H), INK)
    gd = ImageDraw.Draw(glow)
    for r in range(520, 20, -20):
        alpha = int(28 * (1 - r / 540))
        gd.ellipse((cx - r, cy - r, cx + r, cy + r), fill=(INK[0] + alpha, INK[1] + alpha // 3, INK[2]))
    img = Image.blend(img, glow.filter(ImageFilter.GaussianBlur(42)), 0.9)
    d = ImageDraw.Draw(img)

    # A faint instrument grid, not a decorative wallpaper.
    for x in range(0, W, 60):
        d.line((x, 0, x, H), fill=(17, 19, 24), width=1)
    for y in range(0, H, 60):
        d.line((0, y, W, y), fill=(17, 19, 24), width=1)
    return img


def kicker(d, text: str, y: int = 82):
    d.rectangle((54, y, 70, y + 26), fill=EMBER)
    d.text((88, y - 2), text.upper(), font=font(MONO, 20), fill=EMBER)


def footer(d, number: int, label: str = "YOMI FIELD GUIDE"):
    d.line((54, H - 92, W - 54, H - 92), fill=LINE, width=2)
    d.text((54, H - 74), label, font=font(MONO, 18), fill=PAPER_MUTED)
    d.text((W - 54, H - 74), f"{number:02d}", font=font(MONO, 18), fill=EMBER, anchor="ra")


def headline(d, ar: str, en: str, y: int, max_width: int = W - 108, size: int = 78):
    f = font(AR_BOLD, size)
    lines = wrap_ar(d, ar, f, max_width)
    cursor = y
    for line in lines:
        rtl(d, (W - 54, cursor), line, f, PAPER)
        cursor += int(size * 1.28)
    d.text((54, cursor + 8), en.upper(), font=font(EN_BOLD, 22), fill=EMBER)
    return cursor + 52


def body(d, ar: str, y: int, width: int = W - 108, size: int = 32, color=PAPER_MUTED):
    f = font(AR_REG, size)
    cursor = y
    for line in wrap_ar(d, ar, f, width):
        rtl(d, (W - 54, cursor), line, f, color)
        cursor += int(size * 1.65)
    return cursor


def panel(d, box, radius=26, fill=INK_RAISED, outline=LINE, width=2):
    d.rounded_rectangle(box, radius=radius, fill=fill, outline=outline, width=width)


def halftone(d, box, spacing=14, color=(46, 35, 34)):
    x0, y0, x1, y1 = box
    for y in range(y0, y1, spacing):
        for x in range(x0, x1, spacing):
            rr = 2 if (x // spacing + y // spacing) % 3 else 3
            d.ellipse((x - rr, y - rr, x + rr, y + rr), fill=color)


def speech(d, box, ar, size=24):
    panel(d, box, radius=22, fill=PAPER, outline=PAPER, width=1)
    x0, y0, x1, y1 = box
    f = font(AR_BOLD, size)
    lines = wrap_ar(d, ar, f, x1 - x0 - 36)
    total = len(lines) * int(size * 1.5)
    cursor = y0 + (y1 - y0 - total) // 2
    for line in lines:
        rtl(d, (x1 - 18, cursor), line, f, INK)
        cursor += int(size * 1.5)


def phone(d, box, screen: str = "reader"):
    x0, y0, x1, y1 = box
    d.rounded_rectangle(box, radius=42, fill=(5, 6, 8), outline=PAPER_MUTED, width=3)
    inset = 18
    sx0, sy0, sx1, sy1 = x0 + inset, y0 + inset, x1 - inset, y1 - inset
    d.rounded_rectangle((sx0, sy0, sx1, sy1), radius=30, fill=(20, 22, 27))
    if screen == "reader":
        # Three tall webtoon cuts, the thing the reader is actually for.
        cuts = [(0.08, 0.06, 0.92, 0.28), (0.08, 0.32, 0.92, 0.62), (0.08, 0.66, 0.92, 0.94)]
        for i, (a, b, c, e) in enumerate(cuts):
            bx0 = sx0 + (sx1 - sx0) * a
            by0 = sy0 + (sy1 - sy0) * b
            bx1 = sx0 + (sx1 - sx0) * c
            by1 = sy0 + (sy1 - sy0) * e
            d.rounded_rectangle((bx0, by0, bx1, by1), radius=10, fill=PAPER if i != 1 else (214, 208, 196))
            d.ellipse((bx0 + 24, by0 + 18, bx0 + 54, by0 + 48), fill=INK)
            d.line((bx0 + 24, by1 - 34, bx1 - 24, by1 - 34), fill=INK, width=3)
            d.line((bx0 + 24, by1 - 20, bx1 - 56, by1 - 20), fill=INK, width=3)
        d.rounded_rectangle((sx0 + 14, sy0 + 8, sx1 - 14, sy0 + 16), radius=4, fill=EMBER)
    elif screen == "shelf":
        gap = 12
        cw = (sx1 - sx0 - 3 * gap - 24) // 3
        for row in range(2):
            for col in range(3):
                bx0 = sx0 + 12 + col * (cw + gap)
                by0 = sy0 + 56 + row * (cw * 1.45 + gap)
                d.rounded_rectangle((bx0, by0, bx0 + cw, by0 + cw * 1.35), radius=8, fill=PAPER if (row + col) % 2 == 0 else (180, 172, 160))
        d.rounded_rectangle((sx0 + 12, sy0 + 14, sx1 - 90, sy0 + 38), radius=10, fill=INK_CONTAINER)
        d.ellipse((sx1 - 54, sy0 + 14, sx1 - 18, sy0 + 38), fill=EMBER)
    return (sx0, sy0, sx1, sy1)


def arrow(d, x, y, direction=1, color=EMBER, size=36):
    d.line((x - direction * size, y, x + direction * size, y), fill=color, width=8)
    d.line((x + direction * size, y, x + direction * size - direction * 18, y - 18), fill=color, width=8)
    d.line((x + direction * size, y, x + direction * size - direction * 18, y + 18), fill=color, width=8)


def page_one():
    img = page_base(1)
    d = ImageDraw.Draw(img)
    kicker(d, "YOMI / 0.6")
    # The mark: a reading strip with the ember position dot.
    d.rounded_rectangle((54, 154, 846, 470), radius=40, fill=INK_RAISED, outline=LINE, width=2)
    halftone(d, (70, 170, 830, 454), spacing=18, color=(25, 27, 33))
    d.rounded_rectangle((250, 214, 650, 410), radius=24, fill=PAPER)
    for y, w in ((262, 300), (310, 220), (358, 260)):
        d.rounded_rectangle((286, y, 286 + w, y + 16), radius=8, fill=(28, 30, 36))
    d.ellipse((600, 338, 636, 374), fill=EMBER)
    d.text((54, 520), "يامي", font=font(AR_BOLD, 148), fill=PAPER, direction="rtl", language="ar")
    d.text((54, 702), "دليل البداية", font=font(AR_BOLD, 70), fill=EMBER, direction="rtl", language="ar")
    d.text((58, 810), "YOMI FIELD GUIDE", font=font(EN_BOLD, 27), fill=PAPER_MUTED)
    d.line((54, 872, 846, 872), fill=LINE, width=2)
    body(d, "قارئ مانجا ومانهوا، مبني من الصفر. اقرأ ما تملكه، أينما كان، وبلا حساب.", 902, size=30)
    d.text((54, 1040), "رفّك، على وتيرتك.", font=font(AR_BOLD, 38), fill=PAPER, direction="rtl", language="ar")
    # A tiny orbit, the only decorative flourish on the cover.
    for i in range(3):
        r = 42 + i * 16
        d.arc((708 - r, 1000 - r, 708 + r, 1000 + r), 200, 340, fill=EMBER if i == 0 else LINE, width=2)
    d.ellipse((700, 992, 716, 1008), fill=EMBER)
    footer(d, 1)
    return img


def page_two():
    img = page_base(2)
    d = ImageDraw.Draw(img)
    kicker(d, "START HERE")
    y = headline(d, "هذه ليست مانجا.", "This is a map", 116)
    body(d, "هذه الصفحات هي الدليل الذي يصل مع كل تثبيت جديد. اقرأها الآن، ثم افتح رفّك.", y)
    phone(d, (154, 500, 746, 1080), "reader")
    d.text((104, 1118), "01", font=font(MONO, 20), fill=EMBER)
    d.text((146, 1116), "A REAL READER, NOT A MOCKUP", font=font(EN_BOLD, 18), fill=PAPER_MUTED)
    d.text((104, 1154), "كل صفحة هنا صورة حقيقية يقرأها القارئ نفسه.", font=font(AR_REG, 27), fill=PAPER_MUTED, direction="rtl", language="ar")
    footer(d, 2)
    return img


def page_three():
    img = page_base(3)
    d = ImageDraw.Draw(img)
    kicker(d, "YOUR FILES")
    y = headline(d, "مجلدك يصبح مكتبة.", "One folder, one title", 116, size=70)
    body(d, "اختر مجلدًا واحدًا. كل مجلد بداخله عنوان، وكل مجلد فرعي أو أرشيف فصل.", y)
    panel(d, (54, 500, 846, 900))
    # Folder tree drawn as an actual tree.
    d.rounded_rectangle((96, 542, 256, 598), radius=14, fill=EMBER)
    d.text((112, 554), "MANGA", font=font(EN_BOLD, 20), fill=INK)
    rows = [
        ("One Piece", "001.jpg · 002.jpg · 003.jpg", 0),
        ("Solo Leveling", "Chapter 001.cbz", 1),
        ("Dandadan", "Chapter 001.zip", 1),
    ]
    for i, (name, detail, depth) in enumerate(rows):
        yy = 632 + i * 78
        d.line((176, yy - 16, 176, yy + 10), fill=LINE, width=2)
        d.line((176, yy + 10, 226 + depth * 34, yy + 10), fill=LINE, width=2)
        d.text((250 + depth * 34, yy - 8), name, font=font(EN_BOLD, 22), fill=PAPER)
        d.text((250 + depth * 34, yy + 22), detail, font=font(MONO, 15), fill=PAPER_MUTED)
    d.text((96, 936), "لا نقل، لا رفع، لا نسخ.", font=font(AR_BOLD, 28), fill=EMBER, direction="rtl", language="ar")
    footer(d, 3)
    return img


def page_four():
    img = page_base(4)
    d = ImageDraw.Draw(img)
    kicker(d, "PRIVACY")
    y = headline(d, "لا شيء يغادر جهازك.", "Nothing leaves this device", 116)
    body(d, "لا شبكة، ولا حساب، ولا تحليلات. ملفاتك تبقى حيث وضعتها.", y)
    # Lock made from two paper panels.
    d.rounded_rectangle((310, 560, 590, 820), radius=46, fill=INK_RAISED, outline=PAPER_MUTED, width=4)
    d.arc((352, 470, 548, 700), 180, 360, fill=PAPER_MUTED, width=28)
    d.ellipse((430, 650, 470, 690), fill=EMBER)
    d.rounded_rectangle((444, 686, 456, 748), radius=6, fill=EMBER)
    body(d, "هذا الدليل أيضًا ليس اتصالًا: صفحاته مضمّنة داخل التطبيق.", 900, size=28)
    d.rounded_rectangle((54, 1010, 846, 1110), radius=24, fill=EMBER_DEEP)
    d.text((82, 1036), "NO INTERNET PERMISSION", font=font(MONO, 22), fill=PAPER)
    d.text((82, 1068), "In this build, the manifest cannot open a socket.", font=font(EN_REG, 18), fill=(255, 217, 199))
    footer(d, 4)
    return img


def page_five():
    img = page_base(5)
    d = ImageDraw.Draw(img)
    kicker(d, "PROGRESS")
    y = headline(d, "القارئ يتذكّر.", "The reader remembers", 116)
    body(d, "كل صفحة تقرأها تُحفظ. أغلق التطبيق، عُد بعد أسبوع، وستجد مكانك.", y)
    # Progress rail with a bookmark.
    d.line((96, 620, 804, 620), fill=LINE, width=18)
    d.line((96, 620, 560, 620), fill=EMBER, width=18)
    d.ellipse((536, 596, 584, 644), fill=PAPER, outline=EMBER, width=10)
    d.text((96, 664), "PAGE 12 / 40", font=font(MONO, 22), fill=PAPER)
    d.text((804, 664), "30%", font=font(MONO, 22), fill=EMBER, anchor="ra")
    for i, label in enumerate(("lastReadAt", "lastPageRead", "read")):
        box = (54, 760 + i * 120, 846, 850 + i * 120)
        panel(d, box, fill=INK_RAISED)
        d.text((86, box[1] + 24), label, font=font(MONO, 24), fill=EMBER)
        d.text((86, box[1] + 60), (
            "when you last opened this chapter",
            "exactly where you stopped",
            "set only on the final page",
        )[i], font=font(EN_REG, 19), fill=PAPER_MUTED)
    footer(d, 5)
    return img


def page_six():
    img = page_base(6)
    d = ImageDraw.Draw(img)
    kicker(d, "GESTURES")
    y = headline(d, "انقر الحافة. اقلب الصفحة.", "Tap the edge to turn", 116, size=66)
    body(d, "في الوضع الأفقي: الحافة اليمنى أو اليسرى تقلب الصفحة، والوسط يخفي الأدوات.", y)
    panel(d, (54, 520, 846, 1010))
    # Three tap zones, labeled by what they do. Which side means "next" is
    # stated below, because it flips with the reading direction.
    zones = [("TURN", 82, 280, LINE), ("TOOLS", 300, 490, EMBER_DEEP), ("TURN", 510, 818, LINE)]
    for label, x0, x1, color in zones:
        d.rounded_rectangle((x0, 570, x1, 930), radius=28, fill=color)
        d.text(((x0 + x1) // 2, 750), label, font=font(MONO, 20), fill=PAPER, anchor="mm")
    d.line((82, 960, 818, 960), fill=LINE, width=2)
    d.text((104, 1010), "اتجاه القراءة يحدد أي حافة تذهب للأمام.", font=font(AR_BOLD, 28), fill=EMBER, direction="rtl", language="ar")
    d.text((104, 1060), "For right-to-left manga, the left edge goes to the next page.", font=font(EN_REG, 19), fill=PAPER_MUTED)
    footer(d, 6)
    return img


def page_seven():
    img = page_base(7)
    d = ImageDraw.Draw(img)
    kicker(d, "LAYOUTS")
    y = headline(d, "رأسي للمانهوا. أفقي للمانجا.", "Two readers, one chapter", 116, size=62)
    body(d, "بدّل في أي لحظة؛ الموضع الحالي ينتقل معك ولا يُفقد.", y)
    # Two phones side by side, one tall scroll and one spread.
    phone(d, (82, 540, 410, 1020), "reader")
    d.rounded_rectangle((470, 540, 818, 1020), radius=30, fill=(5, 6, 8), outline=PAPER_MUTED, width=3)
    d.rounded_rectangle((490, 560, 798, 1000), radius=20, fill=INK_RAISED)
    for i, xx in enumerate((504, 652)):
        d.rounded_rectangle((xx, 578, xx + 128, 940), radius=8, fill=PAPER)
        d.ellipse((xx + 20, 610, xx + 54, 644), fill=INK)
        for yy in (690, 730, 770):
            d.line((xx + 18, yy, xx + 110, yy), fill=INK, width=3)
    d.text((98, 1050), "VERTICAL", font=font(MONO, 20), fill=EMBER)
    d.text((490, 1050), "HORIZONTAL · SPREAD", font=font(MONO, 20), fill=EMBER)
    footer(d, 7)
    return img


def page_eight():
    img = page_base(8)
    d = ImageDraw.Draw(img)
    kicker(d, "NEXT")
    y = headline(d, "أنهِ الفصل. يبدأ التالي.", "Finish, then continue", 116, size=66)
    body(d, "في التمرير الرأسي يظهر زر الفصل التالي بعد آخر صفحة، وفي الأفقي هو في شريط الأدوات.", y)
    # A stack of chapter cards.
    for i in range(3):
        x0 = 98 + i * 34
        y0 = 540 + i * 42
        panel(d, (x0, y0, x0 + 604, y0 + 330), fill=INK_RAISED if i < 2 else EMBER_DEEP)
        d.text((x0 + 30, y0 + 30), f"CHAPTER {i + 1:02d}", font=font(MONO, 20), fill=EMBER if i < 2 else PAPER)
        d.text((x0 + 30, y0 + 80), ("The beginning", "The middle", "What comes next")[i], font=font(EN_BOLD, 34), fill=PAPER)
    d.text((98, 1030), "READ", font=font(MONO, 18), fill=PAPER_MUTED)
    d.text((760, 1030), "READ", font=font(MONO, 18), fill=PAPER_MUTED)
    arrow(d, 762, 1080, 1)
    footer(d, 8)
    return img


def page_nine():
    img = page_base(9)
    d = ImageDraw.Draw(img)
    kicker(d, "BACKUP")
    y = headline(d, "النسخة الاحتياطية لا تمحو.", "Merge, never overwrite", 116, size=70)
    body(d, "صدّر نسخة، ثم استعدها على جهاز آخر. الدمج يأخذ الأحدث ولا يحذف ما عندك.", y)
    # Two devices and a document between them.
    phone(d, (88, 560, 328, 880), "shelf")
    phone(d, (572, 560, 812, 880), "shelf")
    d.rounded_rectangle((352, 590, 548, 850), radius=20, fill=PAPER)
    d.text((372, 614), "{", font=font(MONO, 42), fill=INK)
    d.text((380, 676), "format: 1", font=font(MONO, 16), fill=INK)
    d.text((380, 704), "titles: 42", font=font(MONO, 16), fill=INK)
    d.text((380, 732), "progress", font=font(MONO, 16), fill=INK)
    arrow(d, 390, 940, -1)
    arrow(d, 510, 940, 1)
    d.text((104, 1000), "أحدث موضع قراءة يفوز.", font=font(AR_BOLD, 30), fill=EMBER, direction="rtl", language="ar")
    d.text((104, 1050), "The later reading position wins; the earliest addedAt is kept.", font=font(EN_REG, 18), fill=PAPER_MUTED)
    footer(d, 9)
    return img


def page_ten():
    img = page_base(10)
    d = ImageDraw.Draw(img)
    kicker(d, "SHELF")
    y = headline(d, "الرفّ ليس سجنًا.", "A shelf you can edit", 116, size=70)
    body(d, "أضف عنوانًا من الرفّ، أزله من المكتبة، أو تصفّحه قبل الإضافة. لا شيء يُحذف من ملفاتك.", y)
    # A grid of covers with one being lifted out.
    for row in range(2):
        for col in range(3):
            x0 = 82 + col * 246
            y0 = 530 + row * 250
            panel(d, (x0, y0, x0 + 200, y0 + 220), fill=INK_RAISED)
            d.rounded_rectangle((x0 + 20, y0 + 20, x0 + 180, y0 + 160), radius=10, fill=PAPER if (row + col) % 2 else (180, 172, 160))
            d.text((x0 + 20, y0 + 176), ("VOL. 01", "SIDE STORY", "NEW" if row else "VOL. 02")[col if row == 0 else 2 - col], font=font(MONO, 15), fill=PAPER_MUTED)
    d.rounded_rectangle((82, 1060, 818, 1130), radius=20, fill=INK_CONTAINER, outline=EMBER, width=2)
    d.text((108, 1080), "+  ADD TO LIBRARY", font=font(MONO, 20), fill=EMBER)
    d.text((792, 1080), "REMOVE", font=font(MONO, 20), fill=PAPER_MUTED, anchor="ra")
    footer(d, 10)
    return img


def page_eleven():
    img = page_base(11)
    d = ImageDraw.Draw(img)
    kicker(d, "READY")
    y = headline(d, "ابدأ الآن.", "Start with one tap", 116, size=86)
    body(d, "اختر مجلد المانجا، أو افتح هذا الدليل. كلاهما يعمل دون إنترنت.", y)
    # Two big doors.
    panel(d, (54, 548, 846, 786), fill=EMBER_DEEP, outline=EMBER)
    d.text((88, 584), "01", font=font(MONO, 28), fill=(255, 217, 199))
    d.text((88, 628), "اختر مجلد المانجا", font=font(AR_BOLD, 44), fill=PAPER, direction="rtl", language="ar")
    d.text((88, 704), "Choose a folder and scan it in place.", font=font(EN_REG, 21), fill=(255, 217, 199))
    panel(d, (54, 824, 846, 1062), fill=INK_RAISED, outline=LINE)
    d.text((88, 860), "02", font=font(MONO, 28), fill=EMBER)
    d.text((88, 904), "افتح دليل يامي", font=font(AR_BOLD, 44), fill=PAPER, direction="rtl", language="ar")
    d.text((88, 980), "Open this guide and read immediately.", font=font(EN_REG, 21), fill=PAPER_MUTED)
    arrow(d, 760, 1006, 1)
    d.text((54, 1112), "YOMI · يامي", font=font(EN_BOLD, 20), fill=PAPER_MUTED)
    footer(d, 11)
    return img


def page_twelve():
    img = page_base(12)
    d = ImageDraw.Draw(img)
    kicker(d, "CODA")
    y = headline(d, "اقرأ جيدًا.", "Read well", 116, size=96)
    body(d, "هذا الدليل ملكك. أعد فتحه في أي وقت من شاشة المكتبة.", y)
    # A calm horizon, the last page of a volume.
    d.ellipse((220, 530, 680, 990), fill=EMBER_DEEP)
    d.ellipse((250, 560, 650, 960), fill=EMBER)
    d.rectangle((0, 860, W, H), fill=INK)
    d.ellipse((160, 650, 740, 1260), fill=INK)
    d.rounded_rectangle((300, 700, 600, 800), radius=28, fill=INK)
    for xx, ww in ((338, 220), (338, 160), (338, 190)):
        pass
    d.text((450, 738), "YOMI", font=font(EN_BOLD, 42), fill=PAPER, anchor="mm")
    d.text((450, 786), "يامي", font=font(AR_BOLD, 26), fill=EMBER, anchor="mm", direction="rtl", language="ar")
    d.text((54, 1120), "v0.6 · 2026", font=font(MONO, 19), fill=PAPER_MUTED)
    footer(d, 12)
    return img


def cover():
    img = page_base(99)
    d = ImageDraw.Draw(img)
    kicker(d, "YOMI / FIELD GUIDE")
    # A simplified, bold version of page one that reads at 56dp in a grid.
    d.rounded_rectangle((54, 190, 846, 640), radius=44, fill=INK_RAISED, outline=LINE, width=2)
    halftone(d, (70, 206, 830, 624), spacing=22, color=(27, 29, 35))
    d.rounded_rectangle((220, 270, 680, 560), radius=30, fill=PAPER)
    for yy, ww in ((330, 330), (390, 240), (450, 300)):
        d.rounded_rectangle((260, yy, 260 + ww, yy + 20), radius=10, fill=(28, 30, 36))
    d.ellipse((604, 438, 650, 484), fill=EMBER)
    d.text((54, 700), "يامي", font=font(AR_BOLD, 132), fill=PAPER, direction="rtl", language="ar")
    d.text((58, 864), "دليل البداية", font=font(AR_BOLD, 56), fill=EMBER, direction="rtl", language="ar")
    d.text((58, 952), "YOMI FIELD GUIDE", font=font(EN_BOLD, 24), fill=PAPER_MUTED)
    d.line((54, 1020, 846, 1020), fill=LINE, width=2)
    d.text((54, 1052), "رفّك، على وتيرتك.", font=font(AR_BOLD, 30), fill=PAPER, direction="rtl", language="ar")
    footer(d, 0, "YOMI / FIELD GUIDE")
    return img


def main():
    OUT.mkdir(parents=True, exist_ok=True)
    pages = [
        page_one(), page_two(), page_three(), page_four(),
        page_five(), page_six(), page_seven(), page_eight(),
        page_nine(), page_ten(), page_eleven(), page_twelve(),
    ]
    for i, img in enumerate(pages, start=1):
        img.save(OUT / f"{i:02d}.png", optimize=True)
    cover().save(COVER, optimize=True)
    print(f"wrote {len(pages)} pages + cover")


if __name__ == "__main__":
    main()
