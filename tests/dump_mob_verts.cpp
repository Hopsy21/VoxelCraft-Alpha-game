// Dumps the vertices the engine builds for one Bedrock mob model, so the result can be looked at.
// usage: dump_mob_verts <model> <texW> <texH> <out.txt> [clip] [time]
#include <cstdio>
#include <cstdlib>
#include <fstream>
#include <string>
#include <vector>

#include "engine/Json.h"
#include "engine/VcAnim.h"
#include "engine/VcModel.h"

using namespace vc;

int main(int argc, char** argv) {
    if (argc < 5) return 1;
    std::ifstream in(argv[1]);
    std::string text{std::istreambuf_iterator<char>(in), {}};
    Json doc;
    std::string err;
    std::vector<VcModel> models;
    if (!Json::parse(text, doc, err) || !parseVcModels(doc, models, err) || models.empty()) {
        std::printf("parse failed: %s\n", err.c_str());
        return 1;
    }
    VcModel& m = models[0];
    VcAnimSet set;
    if (argc > 5) {
        std::ifstream ain(std::string(argv[1]).substr(0, std::string(argv[1]).find(".geo.json")) + ".animation.json");
        std::string atext{std::istreambuf_iterator<char>(ain), {}};
        Json adoc;
        std::string aerr;
        if (!Json::parse(atext, adoc, aerr) || !parseVcAnims(adoc, set, aerr)) std::printf("anims: %s\n", aerr.c_str());
    }
    VcPose pose;
    if (!set.clips.empty() && argc > 6) {
        const int c = set.findEnding(argv[5]);
        const float t = (float)std::atof(argv[6]);
        poseVcClip(set, c, t, m, pose);
        std::printf("clip %s at %.3fs\n", set.clip(c) ? set.clip(c)->name.c_str() : "?", t);
    }
    std::vector<Vertex> v;
    VcTexRect rect;  // the model's own texture, whole
    buildVcModel(m, pose, rect, Vec3(0, 0, 0), 0.0f, 1.0f, v);
    std::FILE* f = std::fopen(argv[4], "w");
    for (const Vertex& q : v) std::fprintf(f, "%.6f %.6f %.6f %.6f %.6f %.3f\n", q.x, q.y, q.z, q.u, q.v, q.light);
    std::fclose(f);
    std::printf("%zu vertices, tex %dx%d\n", v.size(), m.texW, m.texH);
    return 0;
}
