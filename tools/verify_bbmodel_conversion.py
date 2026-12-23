#!/usr/bin/env python3
"""Checks a .bbmodel against the .geo.json and .animation.json made from it by
tools/bbmodel2bedrock.py: every bone, pivot, parent, cube, UV rectangle, key time, key value
and interpolation mode must be the same. Prints one line per model and a summary; exits 1 on
any difference.

    python3 tools/verify_bbmodel_conversion.py OUT_DIR MODEL.bbmodel [MODEL.bbmodel ...] [--identifier ID]
"""
import json
import os
import sys

EPS = 1e-6
problems = []


def near(a, b):
    if isinstance(a, str) or isinstance(b, str):
        return a == b
    return abs(float(a) - float(b)) <= EPS


def check(ok, what):
    if not ok:
        problems.append(what)
    return ok


def cmp_vec3(a, b, what):
    a = a if a else [0, 0, 0]
    b = b if b else [0, 0, 0]
    return check(all(near(a[i], b[i]) for i in range(3)), "%s: %s != %s" % (what, a, b))


def verify(model_path, out_dir, identifier=None):
    with open(model_path) as f:
        doc = json.load(f)
    name = identifier or doc.get("model_identifier") or doc.get("name")
    if name.startswith("geometry."):
        name = name[len("geometry."):]
    geo = json.load(open(os.path.join(out_dir, name + ".geo.json")))
    anim = json.load(open(os.path.join(out_dir, name + ".animation.json")))
    g = geo["minecraft:geometry"][0]
    bones = {b["name"]: b for b in g["bones"]}
    tex = (doc.get("textures") or [{}])[0]
    check(g["description"]["texture_width"] == int(tex.get("uv_width") or 16), "texture_width")
    check(g["description"]["texture_height"] == int(tex.get("uv_height") or 16), "texture_height")

    # --- bones and cubes -------------------------------------------------------------------
    src_bones, src_cubes = {}, {}

    def walk(nodes, parent=None):
        for node in nodes:
            if not isinstance(node, dict):
                continue
            src_bones[node["name"]] = (parent, node.get("origin") or [0, 0, 0], node.get("rotation") or [0, 0, 0])
            src_cubes[node["name"]] = [x for x in doc.get("elements", []) if x["uuid"] in node.get("children", [])]
            walk([c for c in node.get("children", []) if isinstance(c, dict)], node["name"])

    walk(doc.get("outliner", []))
    check(len(bones) == len(src_bones), "bone count %d != %d" % (len(bones), len(src_bones)))
    for bname, (parent, origin, rotation) in src_bones.items():
        if bname not in bones:
            problems.append("bone %s missing" % bname)
            continue
        b = bones[bname]
        cmp_vec3(b.get("pivot"), origin, "bone %s pivot" % bname)
        check(b.get("parent") == parent, "bone %s parent %s != %s" % (bname, b.get("parent"), parent))
        cmp_vec3(b.get("rotation"), rotation, "bone %s rotation" % bname)
        src = src_cubes[bname]
        cubes = b.get("cubes", [])
        if not check(len(cubes) == len(src), "bone %s cubes %d != %d" % (bname, len(cubes), len(src))):
            continue
        for i, (sc, dc) in enumerate(zip(src, cubes)):
            what = "bone %s cube %d" % (bname, i)
            cmp_vec3(dc["origin"], sc["from"], what + " origin")
            cmp_vec3(dc["size"], [sc["to"][k] - sc["from"][k] for k in range(3)], what + " size")
            if sc.get("inflate"):
                check(near(dc.get("inflate", 0), sc["inflate"]), what + " inflate")
            if sc.get("rotation"):
                cmp_vec3(dc.get("rotation"), sc["rotation"], what + " rotation")
                cmp_vec3(dc.get("pivot"), sc.get("origin"), what + " pivot")
            faces = sc.get("faces") or {}
            if sc.get("box_uv"):
                uv = next((f.get("uv") for f in faces.values() if f.get("uv")), [0, 0])
                cmp_vec3([dc["uv"][0], dc["uv"][1], 0], [uv[0], uv[1], 0], what + " box uv")
            else:
                got = dc.get("uv")
                if not isinstance(got, dict):
                    problems.append(what + " has no per-face uv")
                    continue
                for fname, f in faces.items():
                    if not f.get("uv"):
                        continue
                    if fname not in got:
                        problems.append(what + " face %s missing" % fname)
                        continue
                    u = f["uv"]
                    cmp_vec3([got[fname]["uv"][0], got[fname]["uv"][1], 0], [u[0], u[1], 0], what + " %s uv" % fname)
                    cmp_vec3([got[fname]["uv_size"][0], got[fname]["uv_size"][1], 0],
                             [u[2] - u[0], u[3] - u[1], 0], what + " %s uv_size" % fname)

    # --- animations ------------------------------------------------------------------------
    src_anims = {a["name"]: a for a in doc.get("animations", [])}
    got_anims = anim["animations"]
    check(len(got_anims) == len(src_anims), "clip count %d != %d" % (len(got_anims), len(src_anims)))
    for aname, a in src_anims.items():
        if aname not in got_anims:
            problems.append("clip %s missing" % aname)
            continue
        got = got_anims[aname]
        check(near(got.get("animation_length", 0), a.get("length", 0)), "clip %s length" % aname)
        check(got.get("loop") == (a.get("loop") == "loop"), "clip %s loop" % aname)
        # Every keyframe of every channel of every bone.
        src_keys = {}
        for uuid, animator in (a.get("animators") or {}).items():
            if animator.get("type") != "bone":
                continue
            for kf in animator.get("keyframes", []):
                pts = kf.get("data_points") or []
                if not pts:
                    continue
                p = pts[0]
                key = (animator["name"], kf["channel"])
                src_keys.setdefault(key, []).append((round(float(kf["time"]), 6),
                                                     [p.get("x", 0), p.get("y", 0), p.get("z", 0)],
                                                     kf.get("interpolation")))
        got_bones = got.get("bones", {})
        for (bname, chan), keys in src_keys.items():
            if bname not in got_bones or chan not in got_bones[bname]:
                problems.append("clip %s bone %s channel %s missing" % (aname, bname, chan))
                continue
            entries = got_bones[bname][chan]
            if not check(len(entries) == len(keys), "clip %s %s %s keys %d != %d" % (aname, bname, chan, len(entries), len(keys))):
                continue
            for t, value, mode in keys:
                entry = entries.get(str(t))
                if entry is None:
                    entry = entries.get(str(float(t)))
                if entry is None:
                    problems.append("clip %s %s %s key %s missing" % (aname, bname, chan, t))
                    continue
                got_value = entry.get("post") if isinstance(entry, dict) else entry
                got_mode = entry.get("lerp_mode", "linear") if isinstance(entry, dict) else "linear"
                cmp_vec3(got_value, value, "clip %s %s %s key %s" % (aname, bname, chan, t))
                want_mode = "catmullrom" if mode == "catmullrom" else ("step" if mode == "step" else "linear")
                check(got_mode == want_mode, "clip %s %s %s key %s interpolation %s != %s"
                      % (aname, bname, chan, t, got_mode, want_mode))
        # And no key that the source does not have.
        for bname, chans in got_bones.items():
            for chan, entries in chans.items():
                if (bname, chan) not in src_keys:
                    problems.append("clip %s has an extra channel %s %s" % (aname, bname, chan))
    return len(src_bones), sum(len(c) for c in src_cubes.values()), len(src_anims)


def main(argv):
    if len(argv) < 3:
        raise SystemExit(__doc__)
    args = list(argv[1:])
    identifier = None
    if "--identifier" in args:
        i = args.index("--identifier")
        identifier = args[i + 1]
        del args[i:i + 2]
    out_dir, models = args[0], args[1:]
    total_keys = 0
    for path in models:
        before = len(problems)
        bones, cubes, clips = verify(path, out_dir, identifier)
        with open(path) as f:
            doc = json.load(f)
        keys = sum(len(a.get("keyframes", [])) for anim in doc.get("animations", [])
                   for a in anim.get("animators", {}).values())
        total_keys += keys
        status = "OK" if len(problems) == before else "FAIL (%d problems)" % (len(problems) - before)
        print("%-14s %s  %d bones, %d cubes, %d clips, %d keyframes"
              % (os.path.basename(path), status, bones, cubes, clips, keys))
    if problems:
        for p in problems[:40]:
            print("  " + p)
        print("%d differences" % len(problems))
        return 1
    print("all conversions match the Blockbench source (%d keyframes checked)" % total_keys)
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
