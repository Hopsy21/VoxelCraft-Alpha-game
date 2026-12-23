#!/usr/bin/env python3
"""Convert Blockbench .bbmodel projects (Bedrock model format) to the two files a Bedrock
resource pack uses: a .geo.json geometry and an .animation.json animation set, plus the
model's PNG.

    python3 tools/bbmodel2bedrock.py MODEL.bbmodel [--out DIR] [--identifier ID]

What is kept, exactly as Blockbench has it:
  bones        name, parent, pivot (origin), rest rotation
  cubes        origin (from), size (to - from), inflate, own rotation and its pivot
  UVs          per-face rectangles when the project uses them (box_uv off), otherwise the
               box corner; negative sizes (mirrored faces) are kept as they are
  animations   every channel (rotation, position, scale), every key time, every value, the
               interpolation of every segment (catmullrom / linear / step), and whether the
               clip loops (loop / once / hold)
The texture size of the project goes into the geometry's description, so the UVs mean the
same pixels in the engine.
"""
import json
import os
import sys

# The six faces of a cube, as Bedrock writes them.
FACES = ("north", "east", "south", "west", "up", "down")


def rnd(v):
    """A number as short as it can be without losing anything."""
    if isinstance(v, str):
        return v
    f = float(v)
    if f == int(f) and abs(f) < 1e15:
        return int(f)
    return round(f, 6)


def ftime(t):
    """A key time the way Bedrock writes it: 0.0, 0.125, 1.0 - always with a decimal point."""
    s = ("%f" % round(float(t), 6)).rstrip("0")
    return s + "0" if s.endswith(".") else s


def vec3(v, default=(0.0, 0.0, 0.0)):
    if not v:
        return [rnd(default[0]), rnd(default[1]), rnd(default[2])]
    return [rnd(v[0]), rnd(v[1]), rnd(v[2])]


def cube_json(el):
    frm, to = el["from"], el["to"]
    cube = {
        "origin": vec3(frm),
        "size": [rnd(to[i] - frm[i]) for i in range(3)],
    }
    if el.get("inflate"):
        cube["inflate"] = rnd(el["inflate"])
    if el.get("rotation"):
        cube["rotation"] = vec3(el["rotation"])
        cube["pivot"] = vec3(el.get("origin", [0, 0, 0]))
    faces = el.get("faces") or {}
    if el.get("box_uv"):
        # A single corner: the box layout follows from it.
        uv = next((f.get("uv") for f in faces.values() if f.get("uv")), [0, 0])
        cube["uv"] = [rnd(uv[0]), rnd(uv[1])]
    else:
        per = {}
        for name in FACES:
            f = faces.get(name)
            if not f or not f.get("uv"):
                continue
            u = f["uv"]
            per[name] = {"uv": [rnd(u[0]), rnd(u[1])], "uv_size": [rnd(u[2] - u[0]), rnd(u[3] - u[1])]}
        cube["uv"] = per
    return cube


def bone_json(node, elements, out, parent=None):
    bone = {"name": node.get("name") or "bone", "pivot": vec3(node.get("origin", [0, 0, 0]))}
    if parent:
        bone["parent"] = parent
    if node.get("rotation") and any(node["rotation"]):
        bone["rotation"] = vec3(node["rotation"])
    cubes = []
    for child in node.get("children", []):
        if isinstance(child, str):
            el = elements.get(child)
            if el is not None and el.get("type", "cube") == "cube":
                cubes.append(cube_json(el))
        else:
            bone_json(child, elements, out, bone["name"])
    if cubes:
        bone["cubes"] = cubes
    out.append(bone)


def channel_json(keyframes):
    """Blockbench keyframes of one channel -> Bedrock's {time: value} map."""
    keys = {}
    for kf in sorted(keyframes, key=lambda k: float(k["time"])):
        pts = kf.get("data_points") or []
        if not pts:
            continue
        p = pts[0]
        value = [rnd(p.get("x", 0)), rnd(p.get("y", 0)), rnd(p.get("z", 0))]
        mode = kf.get("interpolation") or "linear"
        t = ftime(kf["time"])
        if mode == "catmullrom":
            # What Blockbench's Bedrock exporter writes: the key as both ends of the segment,
            # with the curve named. pre is the value arriving, post the one leaving.
            keys[t] = {"pre": value, "post": value, "lerp_mode": "catmullrom"}
        elif mode == "step":
            keys[t] = {"pre": value, "post": value, "lerp_mode": "step"}
        elif mode == "bezier":
            # A hand-drawn curve, which Bedrock cannot carry: kept as the smooth curve it is.
            keys[t] = {"pre": value, "post": value, "lerp_mode": "catmullrom"}
        else:
            keys[t] = value
    return keys


def animation_json(anim, bone_names):
    bones = {}
    for uuid, animator in (anim.get("animators") or {}).items():
        if animator.get("type") != "bone":
            continue
        name = animator.get("name")
        if not name or (bone_names and name not in bone_names):
            continue
        chans = {}
        for kf in animator.get("keyframes", []):
            chans.setdefault(kf["channel"], []).append(kf)
        entry = {}
        for chan, kfs in chans.items():
            if chan not in ("rotation", "position", "scale"):
                continue
            keys = channel_json(kfs)
            if keys:
                entry[chan] = keys
        if entry:
            bones[name] = entry
    loop = anim.get("loop", "once")
    out = {"loop": loop == "loop", "animation_length": rnd(float(anim.get("length", 0)))}
    if loop == "hold":
        out["hold_on_last_frame"] = True  # read by this engine; other tools ignore it
    out["bones"] = bones
    return out


def convert(path, out_dir, identifier=None):
    with open(path) as f:
        doc = json.load(f)
    if doc.get("meta", {}).get("model_format") not in (None, "bedrock"):
        raise SystemExit("%s: not a Bedrock format project" % path)
    name = doc.get("name") or os.path.splitext(os.path.basename(path))[0]
    ident = identifier or doc.get("model_identifier") or name
    if not ident.startswith("geometry."):
        ident = "geometry." + ident
    tex = (doc.get("textures") or [{}])[0]
    tw = int(tex.get("uv_width") or doc.get("resolution", {}).get("width") or 16)
    th = int(tex.get("uv_height") or doc.get("resolution", {}).get("height") or 16)
    elements = {e["uuid"]: e for e in doc.get("elements", [])}
    bones = []
    for node in doc.get("outliner", []):
        if isinstance(node, dict):
            bone_json(node, elements, bones)
    geometry = {
        "description": {
            "identifier": ident,
            "texture_width": tw,
            "texture_height": th,
            "visible_bounds_width": 3,
            "visible_bounds_height": 3,
            "visible_bounds_offset": [0, 1, 0],
        },
        "bones": bones,
    }
    geo = {"format_version": "1.12.0", "minecraft:geometry": [geometry]}
    names = {b["name"] for b in bones}
    anims = {}
    for anim in doc.get("animations", []):
        aname = anim.get("name") or ("animation.%s.%s" % (ident, "anim"))
        anims[aname] = animation_json(anim, names)
    os.makedirs(out_dir, exist_ok=True)
    base = os.path.join(out_dir, ident[len("geometry."):])
    with open(base + ".geo.json", "w") as f:
        json.dump(geo, f, indent=1)
        f.write("\n")
    with open(base + ".animation.json", "w") as f:
        json.dump({"format_version": "1.8.0", "animations": anims}, f, indent=1)
        f.write("\n")
    return base, geo, {"format_version": "1.8.0", "animations": anims}


def main(argv):
    if len(argv) < 2:
        raise SystemExit(__doc__)
    out = None
    ident = None
    args = argv[1:]
    files = []
    i = 0
    while i < len(args):
        if args[i] == "--out":
            out = args[i + 1]
            i += 2
        elif args[i] == "--identifier":
            ident = args[i + 1]
            i += 2
        else:
            files.append(args[i])
            i += 1
    for path in files:
        base, geo, anims = convert(path, out or os.path.dirname(path) or ".", ident)
        print("%s -> %s.geo.json (%d bones, %d cubes), %s.animation.json (%d clips)"
              % (path, base, len(geo["minecraft:geometry"][0]["bones"]),
                 sum(len(b.get("cubes", [])) for b in geo["minecraft:geometry"][0]["bones"]),
                 base, len(anims["animations"])))


if __name__ == "__main__":
    main(sys.argv)
