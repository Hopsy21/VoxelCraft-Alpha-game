#pragma once
// 4.2.0: keyframe animation for the VC models - the Bedrock .animation.json a Blockbench
// project exports. A clip is a set of channels (rotation, position, scale) per bone, each a
// list of keys in seconds. Bone values are offsets added to the bone's own rest rotation and
// to its pivot, as in Bedrock, and they follow the bone's parents.
#include <cstdint>
#include <map>
#include <string>
#include <vector>

#include "Math.h"

namespace vc {

class Json;
struct VcModel;
struct VcPose;

enum class VcLerp : uint8_t { Linear, Step, Catmull };

struct VcKey {
    float time = 0;
    Vec3 value;
    VcLerp lerp = VcLerp::Linear;  // how the segment that starts here is played
};

struct VcChannel {
    std::vector<VcKey> keys;  // by time
    bool empty() const { return keys.empty(); }
    Vec3 at(float t) const;
};

struct VcBoneAnim {
    VcChannel rotation, position, scale;  // degrees, model pixels, factor
};

struct VcClip {
    std::string name;
    bool loop = true;   // false: plays once and stays on the last frame
    bool hold = false;  // the last frame is the pose that stays (sitting, dying)
    float length = 0;   // seconds
    std::map<std::string, VcBoneAnim> bones;
};

struct VcAnimSet {
    std::vector<VcClip> clips;
    int find(const std::string& name) const;        // exact name, -1 if none
    int findEnding(const std::string& tail) const;  // the clip whose name ends with ".tail"
    const VcClip* clip(int index) const;
};

// Reads the "animations" of a Bedrock .animation.json. False with `error` when there is none.
bool parseVcAnims(const Json& doc, VcAnimSet& out, std::string& error);

// Fills pose.boneRot / bonePos / boneScale for `model` from clip `index` at `time` seconds
// (looped when the clip loops, held at the end otherwise). Bone values add to the rest pose.
void poseVcClip(const VcAnimSet& set, int index, float time, const VcModel& model, VcPose& pose);

}  // namespace vc
