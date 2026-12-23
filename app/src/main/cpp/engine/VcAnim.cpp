#include "VcAnim.h"

#include <algorithm>
#include <cmath>
#include <cstdlib>

#include "Json.h"
#include "VcModel.h"

namespace vc {

namespace {

Vec3 lerp3(const Vec3& a, const Vec3& b, float t) {
    return Vec3(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t, a.z + (b.z - a.z) * t);
}

// The smooth curve Blockbench writes as "lerp_mode": "catmullrom": one cubic through p1..p2
// whose tangents come from p0 and p3 (uniform Catmull-Rom, t in 0..1 between p1 and p2).
float catmull1(float p0, float p1, float p2, float p3, float t) {
    return 0.5f * (2 * p1 + (-p0 + p2) * t + (2 * p0 - 5 * p1 + 4 * p2 - p3) * t * t + (-p0 + 3 * p1 - 3 * p2 + p3) * t * t * t);
}

Vec3 catmull3(const Vec3& p0, const Vec3& p1, const Vec3& p2, const Vec3& p3, float t) {
    return Vec3(catmull1(p0.x, p1.x, p2.x, p3.x, t), catmull1(p0.y, p1.y, p2.y, p3.y, t), catmull1(p0.z, p1.z, p2.z, p3.z, t));
}

Vec3 readVec(const Json& v, const Vec3& def = Vec3()) {
    if (!v.isArray() || v.size() < 3) return def;
    return Vec3((float)v[0].num(def.x), (float)v[1].num(def.y), (float)v[2].num(def.z));
}

void readChannel(const Json& ch, VcChannel& out) {
    if (!ch.isObject()) return;
    for (const std::string& k : ch.keys()) {
        VcKey key;
        key.time = (float)std::atof(k.c_str());
        const Json& v = ch[k];
        if (v.isArray()) {
            key.value = readVec(v);
        } else if (v.isObject()) {
            // {"pre": [...], "post": [...], "lerp_mode": "catmullrom"}
            key.value = readVec(v.has("post") ? v["post"] : v["pre"]);
            const std::string mode = v["lerp_mode"].str("");
            key.lerp = mode == "catmullrom" ? VcLerp::Catmull : mode == "step" ? VcLerp::Step : VcLerp::Linear;
        } else {
            continue;
        }
        out.keys.push_back(key);
    }
    std::sort(out.keys.begin(), out.keys.end(), [](const VcKey& a, const VcKey& b) { return a.time < b.time; });
}

}  // namespace

Vec3 VcChannel::at(float t) const {
    if (keys.empty()) return Vec3();
    if (keys.size() == 1 || t <= keys.front().time) return keys.front().value;
    if (t >= keys.back().time) return keys.back().value;
    // The segment that holds t: keys[i] .. keys[i+1] (binary search, keys are sorted).
    size_t lo = 0, hi = keys.size() - 1;
    while (lo + 1 < hi) {
        const size_t mid = (lo + hi) / 2;
        if (keys[mid].time <= t) lo = mid; else hi = mid;
    }
    const VcKey& a = keys[lo];
    const VcKey& b = keys[lo + 1];
    const float span = b.time - a.time;
    const float u = span > 1e-6f ? (t - a.time) / span : 1.0f;
    switch (a.lerp) {
        case VcLerp::Step: return a.value;
        case VcLerp::Catmull: {
            const Vec3& p0 = lo > 0 ? keys[lo - 1].value : a.value;
            const Vec3& p3 = lo + 2 < keys.size() ? keys[lo + 2].value : b.value;
            return catmull3(p0, a.value, b.value, p3, u);
        }
        default: return lerp3(a.value, b.value, u);
    }
}

int VcAnimSet::find(const std::string& name) const {
    for (size_t i = 0; i < clips.size(); ++i)
        if (clips[i].name == name) return (int)i;
    return -1;
}

int VcAnimSet::findEnding(const std::string& tail) const {
    for (size_t i = 0; i < clips.size(); ++i) {
        const std::string& n = clips[i].name;
        if (n.size() >= tail.size() && n.compare(n.size() - tail.size(), tail.size(), tail) == 0 &&
            (n.size() == tail.size() || n[n.size() - tail.size() - 1] == '.'))
            return (int)i;
    }
    return -1;
}

const VcClip* VcAnimSet::clip(int index) const {
    return index >= 0 && index < (int)clips.size() ? &clips[(size_t)index] : nullptr;
}

bool parseVcAnims(const Json& doc, VcAnimSet& out, std::string& error) {
    const Json& anims = doc["animations"];
    if (!anims.isObject() || anims.size() == 0) {
        error = "no animations";
        return false;
    }
    for (const std::string& name : anims.keys()) {
        const Json& a = anims[name];
        if (!a.isObject()) continue;
        VcClip clip;
        clip.name = name;
        const Json& loop = a["loop"];
        clip.loop = loop.isNumber() ? loop.num(1) != 0 : loop.boolean(true);
        clip.hold = a["hold_on_last_frame"].boolean(false);
        clip.length = (float)a["animation_length"].num(0);
        const Json& bones = a["bones"];
        for (const std::string& bone : bones.keys()) {
            VcBoneAnim ba;
            readChannel(bones[bone]["rotation"], ba.rotation);
            readChannel(bones[bone]["position"], ba.position);
            readChannel(bones[bone]["scale"], ba.scale);
            if (!ba.rotation.empty() || !ba.position.empty() || !ba.scale.empty()) clip.bones[bone] = ba;
        }
        out.clips.push_back(std::move(clip));
    }
    if (out.clips.empty()) {
        error = "no clips";
        return false;
    }
    return true;
}

void poseVcClip(const VcAnimSet& set, int index, float time, const VcModel& model, VcPose& pose) {
    const size_t n = model.bones.size();
    pose.boneRot.assign(n, Vec3());
    pose.bonePos.assign(n, Vec3());
    pose.boneScale.assign(n, Vec3(1, 1, 1));
    const VcClip* clip = set.clip(index);
    if (!clip) return;
    float t = time;
    if (clip->length > 1e-5f) {
        if (clip->loop) {
            t = std::fmod(t, clip->length);
            if (t < 0) t += clip->length;
        } else {
            t = std::min(std::max(t, 0.0f), clip->length);
        }
    }
    for (const auto& [name, ba] : clip->bones) {
        const int b = model.bone(name);
        if (b < 0) continue;
        if (!ba.rotation.empty()) pose.boneRot[(size_t)b] = pose.boneRot[(size_t)b] + ba.rotation.at(t);
        if (!ba.position.empty()) pose.bonePos[(size_t)b] = pose.bonePos[(size_t)b] + ba.position.at(t);
        if (!ba.scale.empty()) {
            const Vec3 s = ba.scale.at(t);
            pose.boneScale[(size_t)b] = Vec3(pose.boneScale[(size_t)b].x * s.x, pose.boneScale[(size_t)b].y * s.y,
                                             pose.boneScale[(size_t)b].z * s.z);
        }
    }
}

}  // namespace vc
