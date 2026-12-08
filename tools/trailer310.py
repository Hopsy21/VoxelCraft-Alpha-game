#!/usr/bin/env python3
"""VoxelCraft 3.1.0: the 2-minute trailer for the store page (1920x1080, 30 fps, no narration).

Footage: <film dir>/<shot>/f_*.png from tests/film/trailer_film.cpp, filmed in the current game with
VC_FILM_PACK=<the New Tools add-on> so the new axes, shovels and brusher show.
Music: a WAV (the soundtrack); <music offset> seconds of it are skipped so its big finale lands on ours.
Logos: <assets>/vs_intro.(jpg|png) (VoxelSoftworks), <assets>/logo_big.png (VoxelCraft logo 6),
<assets>/vs_moss.png (the mossy VS), <assets>/cuts.json (letter columns of logo_big), <assets>/pixel.ttf.
Run: python3 tools/trailer310.py <film dir> <assets dir> <music.wav> <music offset> <out.mp4>
"""
import json
import math
import os
import subprocess
import sys

from PIL import Image, ImageDraw, ImageFilter, ImageFont

FILM, ASSETS, MUSIC, MOFF, OUT = sys.argv[1], sys.argv[2], sys.argv[3], float(sys.argv[4]), sys.argv[5]
PREVIEW = os.environ.get("PREVIEW")  # "t1,t2,..." -> stills only
W, H, FPS, XF = 1920, 1080, 30, 0.5
GOLD, WHITE, DIM, INK = (255, 214, 102), (240, 242, 246), (180, 186, 196), (20, 18, 16)
PIX = os.path.join(ASSETS, "pixel.ttf")
BOLD = "/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf"
_fonts, _frames, _cache = {}, {}, {}


def font(size, path=PIX):
    if (size, path) not in _fonts:
        _fonts[(size, path)] = ImageFont.truetype(path, size)
    return _fonts[(size, path)]


def ease(t):
    t = max(0.0, min(1.0, t))
    return t * t * (3 - 2 * t)


def out_back(t):  # overshoots a little, then settles: the letters land with a bounce
    t = max(0.0, min(1.0, t))
    c = 1.7
    return 1 + (c + 1) * (t - 1) ** 3 + c * (t - 1) ** 2


def text(img, xy, s, size, fill, alpha=1.0, anchor="la", outline=4, path=PIX):
    if alpha <= 0.01:
        return
    lay = Image.new("RGBA", img.size, (0, 0, 0, 0))
    d = ImageDraw.Draw(lay)
    d.text(xy, s, font=font(size, path), fill=fill + (255,), anchor=anchor, stroke_width=outline, stroke_fill=INK + (255,))
    if alpha < 1:
        lay.putalpha(lay.split()[3].point(lambda v: int(v * alpha)))
    img.alpha_composite(lay)


# ---------------------------------------------------------------- footage
def frames_of(shot):
    if shot not in _frames:
        d = os.path.join(FILM, shot)
        _frames[shot] = [os.path.join(d, f) for f in sorted(os.listdir(d)) if f.startswith("f_")]
    return _frames[shot]


def shot_frame(shot, t, a=0.0, b=None, dur=4.0):
    """Frame of a shot at t seconds into a clip that shows its seconds a..b stretched over dur."""
    fr = frames_of(shot)
    n = len(fr)
    b = n / FPS if b is None else b
    src = a + (b - a) * max(0.0, min(1.0, t / dur))
    i = max(0, min(n - 1, int(src * FPS)))
    key = (shot, i)
    if key not in _cache:
        if len(_cache) > 64:
            _cache.clear()
        im = Image.open(fr[i]).convert("RGB")
        # 1200x540 (20:9) -> 1920x1080: fill the height, keep the middle.
        s = H / im.height
        im = im.resize((round(im.width * s), H), Image.LANCZOS)
        x = (im.width - W) // 2
        _cache[key] = im.crop((x, 0, x + W, H))
    return _cache[key]


class Clip:
    def __init__(self, shot, dur, a=0.0, b=None, caption=None, sub=None):
        self.shot, self.dur, self.a, self.b, self.caption, self.sub = shot, dur, a, b, caption, sub

    def render(self, t):
        f = shot_frame(self.shot, t, self.a, self.b, self.dur).copy().convert("RGBA")
        if self.caption:
            a = min(ease((t - 0.25) / 0.5), ease((self.dur - 0.3 - t) / 0.5))
            band = Image.new("RGBA", (W, 230), (0, 0, 0, 0))
            bd = ImageDraw.Draw(band)
            for y in range(230):  # soft dark band at the bottom, so the words read on any picture
                bd.line([(0, y), (W, y)], fill=(0, 0, 0, int(150 * (y / 230) ** 1.4 * a)))
            f.alpha_composite(band, (0, H - 230))
            slide = int(40 * (1 - ease((t - 0.25) / 0.5)))
            f2 = Image.new("RGBA", (W, H), (0, 0, 0, 0))
            ImageDraw.Draw(f2).rectangle((80 - slide, H - 172, 92 - slide, H - 72), fill=GOLD + (int(255 * a),))
            f.alpha_composite(f2)
            text(f, (118 - slide, H - 176), self.caption, 64, GOLD, a)
            if self.sub:
                text(f, (120 - slide, H - 100), self.sub, 32, WHITE, a * ease((t - 0.5) / 0.5), outline=3)
        return f


class Card:
    def __init__(self, fn, dur):
        self.fn, self.dur = fn, dur

    def render(self, t):
        return self.fn(t, self.dur).convert("RGBA")


# ---------------------------------------------------------------- logo cards
def vs_intro(t, dur):
    """VoxelSoftworks: the picture assembles from big voxels, a light sweeps the name, then it fades."""
    src = _cache.get("vs_src")
    if src is None:
        p = next(os.path.join(ASSETS, n) for n in ("vs_intro.jpg", "vs_intro.png") if os.path.exists(os.path.join(ASSETS, n)))
        im = Image.open(p).convert("RGB")
        s = max(W / im.width, H / im.height)
        im = im.resize((round(im.width * s), round(im.height * s)), Image.LANCZOS)
        x, y = (im.width - W) // 2, (im.height - H) // 2
        src = _cache["vs_src"] = im.crop((x, y, x + W, y + H))
    k = ease(t / 1.8)
    block = max(1, int(round(96 * (1 - k) ** 2)))  # 96 px voxels -> sharp
    zoom = 1.08 - 0.08 * ease(t / dur)
    im = src.resize((round(W * zoom), round(H * zoom)), Image.LANCZOS)
    x, y = (im.width - W) // 2, (im.height - H) // 2
    im = im.crop((x, y, x + W, y + H))
    if block > 1:
        im = im.resize((max(1, W // block), max(1, H // block)), Image.BILINEAR).resize((W, H), Image.NEAREST)
    im = im.convert("RGBA")
    # the light sweep over the name (a soft slanted band, 2.2 s .. 3.2 s)
    st = (t - 2.2) / 1.0
    if 0 < st < 1:
        band = Image.new("L", (W, H), 0)
        cx = int(-300 + st * (W + 600))
        ImageDraw.Draw(band).polygon([(cx - 90, 0), (cx + 30, 0), (cx + 330, H), (cx + 210, H)], fill=120)
        band = band.filter(ImageFilter.GaussianBlur(40))
        im = Image.composite(Image.new("RGBA", (W, H), (255, 255, 255, 255)), im, band.point(lambda v: int(v * 0.5)))
    fade = min(ease(t / 0.5), ease((dur - t) / 0.7))
    return Image.blend(Image.new("RGB", (W, H), (0, 0, 0)), im.convert("RGB"), fade)


def _logo_letters():
    if "letters" not in _cache:
        big = Image.open(os.path.join(ASSETS, "logo_big.png")).convert("RGBA")
        cuts = json.load(open(os.path.join(ASSETS, "cuts.json")))
        _cache["letters"] = (big, [(cuts[i], big.crop((cuts[i], 0, cuts[i + 1], big.height))) for i in range(len(cuts) - 1)])
    return _cache["letters"]


def draw_logo(f, t, cy, width, drop=True, shine_at=None):
    """The VoxelCraft logo: letters fall in one after another and bounce, a light runs over them."""
    big, letters = _logo_letters()
    s = width / big.width
    lw, lh = round(big.width * s), round(big.height * s)
    x0, y0 = (W - lw) // 2, cy - lh // 2
    lay = Image.new("RGBA", (W, H), (0, 0, 0, 0))
    for i, (cx, im) in enumerate(letters):
        k = out_back((t - 0.12 * i) / 0.55) if drop else 1.0
        if k <= 0:
            continue
        small = im.resize((max(1, round(im.width * s)), lh), Image.NEAREST)
        lay.alpha_composite(small, (x0 + round(cx * s), int(y0 - (1 - k) * 260)))
    if shine_at is not None and 0 < t - shine_at < 1.1:
        st = (t - shine_at) / 1.1
        band = Image.new("L", (W, H), 0)
        cx = int(x0 - 200 + st * (lw + 400))
        ImageDraw.Draw(band).polygon([(cx, y0 - 20), (cx + 70, y0 - 20), (cx + 20, y0 + lh + 20), (cx - 50, y0 + lh + 20)], fill=95)
        band = band.filter(ImageFilter.GaussianBlur(18))
        a = Image.composite(band, Image.new("L", (W, H), 0), lay.split()[3])
        lay.alpha_composite(Image.merge("RGBA", (Image.new("L", (W, H), 255),) * 3 + (a,)))
    f.alpha_composite(lay)
    return y0 + lh


def blurred(shot, t, a, b, dur, r=6, dark=0.35):
    f = shot_frame(shot, t, a, b, dur).filter(ImageFilter.GaussianBlur(r))
    return Image.blend(f, Image.new("RGB", (W, H), (0, 0, 0)), dark).convert("RGBA")


def title_card(t, dur):
    f = blurred("v01_village_fly", t, 0, 6, dur, r=3, dark=0.25)
    bottom = draw_logo(f, t, 430, 1500, shine_at=2.0)
    a = ease((t - 1.7) / 0.6)
    text(f, (W // 2, bottom + 70), "BY VOXELSOFTWORKS", 46, GOLD, a, anchor="mm")
    text(f, (W // 2, bottom + 140), "Made with love and people with autism", 36, WHITE, ease((t - 2.4) / 0.6), anchor="mm", outline=3)
    return Image.blend(Image.new("RGB", (W, H), (0, 0, 0)), f.convert("RGB"), min(1, ease(t / 0.4)))


def finale_logo(t, dur):
    f = shot_frame("t30_finale", t, 8, None, dur).convert("RGBA")
    if t > 1.0:
        bottom = draw_logo(f, t - 1.0, 330, 1300, shine_at=1.6)
        text(f, (W // 2, bottom + 70), "NOW ON GOOGLE PLAY", 50, WHITE, ease((t - 2.6) / 0.7), anchor="mm")
    return f.convert("RGB")


def end_card(t, dur):
    f = Image.new("RGBA", (W, H), (0, 0, 0, 255))
    g = ImageDraw.Draw(f)
    for y in range(H):  # the blue of the mossy VS picture
        c = (int(40 + 60 * (1 - y / H)), int(70 + 90 * (1 - y / H)), int(140 + 90 * (1 - y / H)))
        g.line([(0, y), (W, y)], fill=c + (255,))
    vs = _cache.get("vs_moss")
    if vs is None:
        im = Image.open(os.path.join(ASSETS, "vs_moss.png")).convert("RGB")
        # keep only the VS letters (the picture's own blue becomes see-through)
        px = im.load()
        a = Image.new("L", im.size, 0)
        ap = a.load()
        for y in range(im.height):
            for x in range(im.width):
                r, gg, b = px[x, y]
                ap[x, y] = 0 if (b > r + 40 and b > gg + 10 and y < 660) or y >= 660 else 255
        im = im.convert("RGBA")
        im.putalpha(a)
        vs = _cache["vs_moss"] = im.crop((150, 230, 870, 660))
    k = out_back(t / 0.8)
    s = 0.8 * max(0.01, k)
    bob = int(6 * math.sin(t * 2.2))
    im = vs.resize((max(1, round(vs.width * s)), max(1, round(vs.height * s))), Image.NEAREST)
    f.alpha_composite(im, ((W - im.width) // 2, 70 + (int(vs.height * 0.8) - im.height) // 2 + bob))
    text(f, (W // 2, 470), "VOXELSOFTWORKS TEAM", 58, GOLD, ease((t - 0.6) / 0.6), anchor="mm")
    rows = [("Created by", "Hoppy_Hopsy21"), ("Co-developer", "IMGMINE"), ("Music", "\"voxel sanctuary\"")]
    for i, (a_, b_) in enumerate(rows):
        al = ease((t - 1.2 - 0.35 * i) / 0.5)
        text(f, (W // 2 - 30, 580 + i * 78), a_, 36, DIM, al, anchor="rm", outline=3)
        text(f, (W // 2 + 30, 580 + i * 78), b_, 40, WHITE, al, anchor="lm", outline=3)
    text(f, (W // 2, 820), "Made with love and people with autism", 34, WHITE, ease((t - 2.3) / 0.6), anchor="mm", outline=3, path=BOLD)
    text(f, (W // 2, 885), "VOXELCRAFT 1.0.0.0  ·  NOW ON GOOGLE PLAY", 40, GOLD, ease((t - 2.6) / 0.6), anchor="mm")
    text(f, (W // 2, 960), "Footage from the game. Not affiliated with Mojang or Microsoft.", 24, DIM, ease((t - 3.0) / 0.6), anchor="mm",
         outline=2, path=BOLD)
    return Image.blend(f.convert("RGB"), Image.new("RGB", (W, H), (0, 0, 0)), ease((t - dur + 1.4) / 1.4))


ENGINE_NOT = ["Minecraft: Java Edition", "Minecraft: Bedrock Edition", "Minetest", "Luanti", "Hytale",
              "Survivalcraft 2", "Exploration Craft", "Craftsman", "Mini Block Craft", "Build Block Craft",
              "Crafting and Building", "Wild West Craft & MultiCraft", "PlanetCraft", "Pixel Gun 3D & Pixel Gun games"]


def depth_card(t, dur):
    f = blurred("t53_cave_mine", t, 0, 3, dur, r=10, dark=0.6)
    im = _cache.get("depth")
    if im is None:
        im = _cache["depth"] = Image.open(os.path.join(ASSETS, "depth_slice.png")).convert("RGBA")
    k = 0.96 + 0.04 * ease(t / dur)
    w = im.resize((round(1760 * k), round(1760 * k * im.height / im.width)), Image.LANCZOS)
    f.alpha_composite(w, ((W - w.width) // 2, (H - w.height) // 2 + 40))
    text(f, (W // 2, 90), "HOW DEEP DO YOU DIG?", 64, GOLD, ease(t / 0.5), anchor="mm")
    return f.convert("RGB")


def watch_card(t, dur):
    f = blurred("h01_gemini_alpha", t, 3.0, None, dur, r=14, dark=0.75)
    im = _cache.get("watch")
    if im is None:
        im = _cache["watch"] = Image.open(os.path.join(ASSETS, "voxwrista.png")).convert("RGBA")
    s = 760 / im.height * (0.92 + 0.08 * ease(t / dur))
    w = im.resize((round(im.width * s), round(im.height * s)), Image.LANCZOS)
    f.alpha_composite(w, (W // 2 - w.width // 2 - 380, (H - w.height) // 2))
    text(f, (W // 2 + 80, 440), "VOXWRISTA", 76, GOLD, ease((t - 0.3) / 0.5), anchor="lm")
    text(f, (W // 2 + 80, 530), "VoxelCraft on the wrist", 40, WHITE, ease((t - 0.7) / 0.5), anchor="lm", outline=3, path=BOLD)
    text(f, (W // 2 + 80, 590), "Amazfit Bip 6", 36, DIM, ease((t - 1.0) / 0.5), anchor="lm", outline=3, path=BOLD)
    return f.convert("RGB")


def story_card(t, dur):
    f = blurred("h01_gemini_alpha", t, 3.0, None, dur, r=8, dark=0.6)
    text(f, (W // 2, 210), "WHO MADE THE CONTENT", 72, GOLD, ease(t / 0.5), anchor="mm")
    lines = ["I put together VoxelCraft as Technophobic, a man with autism,", "with love for people.",
             "It is built from uncompiled code with Claude Code,", "and IMGMINE helped as co-developer.",
             "The sounds come from Minetest."]
    for i, ln in enumerate(lines):
        text(f, (W // 2, 360 + i * 90 + (40 if i >= 2 else 0) + (40 if i >= 4 else 0)), ln, 44, WHITE,
             ease((t - 0.5 - 0.4 * i) / 0.5), anchor="mm", outline=3, path=BOLD)
    return f.convert("RGB")


def engine_card(t, dur):
    f = blurred("s24_boat", t, 0, None, dur, r=8, dark=0.55)
    text(f, (W // 2, 120), "OUR OWN ENGINE", 76, GOLD, ease(t / 0.5), anchor="mm")
    text(f, (W // 2, 210), "VoxelCraft contains no decompiled or borrowed engine code from:", 34, WHITE, ease((t - 0.3) / 0.5),
         anchor="mm", outline=3, path=BOLD)
    half = (len(ENGINE_NOT) + 1) // 2
    for i, name in enumerate(ENGINE_NOT):
        col, row = divmod(i, half)
        al = ease((t - 0.6 - 0.08 * i) / 0.4)
        text(f, (380 + col * 620, 290 + row * 66), "×  " + name, 34, WHITE, al, anchor="lm", outline=3, path=BOLD)
    text(f, (W // 2, 790 + 30), "Its native library is its own:  libvoxelcraft.so", 42, (150, 230, 110), ease((t - 2.0) / 0.5),
         anchor="mm", outline=3, path=BOLD)
    text(f, (W // 2, 900), "C++  ·  Android SDK & NDK  ·  Android Gradle", 32, DIM, ease((t - 2.4) / 0.5), anchor="mm", outline=2, path=BOLD)
    return f.convert("RGB")


def not_card(t, dur):
    f = blurred("v01_village_fly", t, 0, None, dur, r=8, dark=0.55)
    text(f, (W // 2, 380), "WHAT VOXELCRAFT IS NOT", 76, GOLD, ease(t / 0.5), anchor="mm")
    text(f, (W // 2, 500), "No Mojang textures, sounds, music or code", 40, WHITE, ease((t - 0.4) / 0.5), anchor="mm", outline=3, path=BOLD)
    text(f, (W // 2, 565), "No decompiled engines  ·  no files from any other game", 40, WHITE, ease((t - 0.7) / 0.5), anchor="mm",
         outline=3, path=BOLD)
    text(f, (W // 2, 680), "Sounds: CC0 and Minetest Game libraries (free licences)  ·  music made for VoxelCraft", 28, DIM,
         ease((t - 1.2) / 0.5), anchor="mm", outline=2, path=BOLD)
    text(f, (W // 2, 725), "Not affiliated with Mojang, Microsoft or the makers of any game named in this video", 28, DIM,
         ease((t - 1.4) / 0.5), anchor="mm", outline=2, path=BOLD)
    return f.convert("RGB")


# ---------------------------------------------------------------- the cut
C = Clip
TIMELINE = [
    Card(vs_intro, 5.0),
    Card(title_card, 6.5),
    C("v01_village_fly", 4.6, a=0.7, caption="EXPLORE ENDLESS WORLDS", sub="villages, forests, deserts and frozen peaks"),
    C("v05_dappled", 3.6, caption="MODERN BIOMES", sub="Dappled Forest"),
    C("s19_0_snowy_taiga", 3.0, caption="MODERN BIOMES", sub="Snowy Taiga"),
    C("s19_1_desert", 3.0, caption="MODERN BIOMES", sub="Desert"),
    C("s19_2_mountains", 3.0, caption="MODERN BIOMES", sub="Mountains"),
    C("s19_3_ice_plains", 3.0, caption="MODERN BIOMES", sub="Ice Plains"),
    C("t52_taiga_tour", 5.0, caption="MODERN BIOMES", sub="a walk through the taiga forest"),
    C("t40_tools", 5.4, caption="CRAFT YOUR TOOLS", sub="new axes, shovels and the brusher"),
    C("t53_cave_mine", 5.4, a=0, b=5.6, caption="MINE THE DEPTHS", sub="coal, iron, bronze, steel and ruby"),
    Card(depth_card, 6.0),
    C("t51_house_start", 4.6, caption="BUILD ANYTHING", sub="block by block"),
    C("t51_house_full", 5.0, caption="BUILD ANYTHING", sub="a whole house, block by block"),
    C("g03_archaeology", 4.6, a=0, b=5.0, caption="DIG UP THE PAST", sub="brush away the dust, find what is hidden"),
    C("b07_train", 4.0, a=0, b=3.4, caption="RIDE THE RAILS", sub="trains, crossings and a whole subway"),
    C("t50_mobs_day", 4.6, caption="LIVING WORLDS", sub="animals by day"),
    C("t50_mobs_night", 4.6, caption="LIVING WORLDS", sub="monsters by night"),
    C("c05_corner_biomes", 5.0, caption="THE CORNERSTONE", sub="dimension 1 of 3: quarries, the blue coast, the wasteland, meadows"),
    C("x04b_celestial_arrive", 4.6, a=1.6, caption="THE CELESTIAL REACH", sub="dimension 2 of 3"),
    C("s30_void_forest", 4.4, caption="THE CRIMSON VOID", sub="dimension 3 of 3"),
    C("s32_boss", 4.4, caption="FACE THE CRIMSON MAN"),
    C("t31_addons", 4.6, caption="MAKE IT YOURS", sub="add-ons, texture packs and shaders"),
    C("t31_creator", 4.6, caption="THE CREATOR", sub="your own blocks, items and creatures"),
    C("s15_creative", 3.8, caption="PLAY YOUR WAY", sub="survival or creative"),
    C("s24_boat", 3.8),
    Card(finale_logo, 8.5),
    C("h01_gemini_alpha", 4.6, caption="WHERE IT STARTED", sub="v0.0.5: one 160 KB HTML page, made with Gemini"),
    C("h02_base44", 4.6, caption="WHERE IT STARTED", sub="then Base44: the second prototype"),
    Card(watch_card, 5.0),
    Card(engine_card, 6.5),
    Card(not_card, 5.0),
    Card(story_card, 6.5),
    Card(end_card, 8.0),
]


# 3.1.0: the clips share out what is left of two minutes (the cards keep their length).
TARGET = None  # 1.0.0.0: longer than 2 minutes is fine; clips keep their own lengths


def layout():
    fixed = sum(c.dur for c in TIMELINE if isinstance(c, Card)) - XF * (len(TIMELINE) - 1)
    clips = [c for c in TIMELINE if isinstance(c, Clip)]
    k = 1.0 if TARGET is None else (TARGET - fixed) / sum(c.dur for c in clips)
    for c in clips:
        c.dur = round(c.dur * k, 3)
    starts, t = [], 0.0
    for i, c in enumerate(TIMELINE):
        starts.append(t)
        t += c.dur - (XF if i < len(TIMELINE) - 1 else 0)
    return starts, t


STARTS, TOTAL = layout()


def frame_at(t):
    out = None
    for c, s in zip(TIMELINE, STARTS):
        if s - 1e-6 <= t < s + c.dur:
            im = c.render(t - s).convert("RGB")
            if out is None:
                out = im
            else:  # the crossfade into the next clip
                out = Image.blend(out, im, ease((t - s) / XF))
    return out if out is not None else Image.new("RGB", (W, H))


def audio(path):
    fade_at = TOTAL - 3.0
    subprocess.run(["ffmpeg", "-y", "-loglevel", "error", "-stream_loop", "-1", "-ss", str(MOFF), "-t", "%.3f" % TOTAL, "-i", MUSIC,
                    "-af", "afade=t=in:st=0:d=1.2,afade=t=out:st=%.2f:d=3.0,loudnorm=I=-15:TP=-1.5:LRA=11,aresample=48000" % fade_at,
                    "-ac", "2", path], check=True)


if __name__ == "__main__":
    print("clips: %d, length: %.1f s" % (len(TIMELINE), TOTAL), flush=True)
    if PREVIEW:
        for x in PREVIEW.split(","):
            frame_at(float(x)).save(os.path.join(os.path.dirname(OUT), "preview_%05.1f.png" % float(x)))
        sys.exit(0)
    wav = OUT[:-4] + ".wav"
    audio(wav)
    enc = subprocess.Popen(["ffmpeg", "-y", "-loglevel", "error", "-f", "rawvideo", "-pix_fmt", "rgb24", "-s", "%dx%d" % (W, H),
                            "-r", str(FPS), "-i", "-", "-i", wav, "-map", "0:v", "-map", "1:a", "-c:v", "libx264", "-crf", "18",
                            "-preset", "medium", "-pix_fmt", "yuv420p", "-c:a", "aac", "-b:a", "192k", "-shortest",
                            "-movflags", "+faststart", OUT], stdin=subprocess.PIPE)
    n = int(TOTAL * FPS)
    for fi in range(n):
        enc.stdin.write(frame_at(fi / FPS).tobytes())
        if fi % 300 == 0:
            print("frame %d / %d" % (fi, n), flush=True)
    enc.stdin.close()
    enc.wait()
    print("wrote", OUT)
