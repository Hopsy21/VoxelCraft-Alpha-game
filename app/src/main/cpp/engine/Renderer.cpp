#include "Renderer.h"

#include <cstring>

#include <android/log.h>

#include <algorithm>
#include <chrono>
#include <cmath>
#include <cstddef>

#include "Blocks.h"
#include "Shaders.h"

#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, "VoxelCraft", __VA_ARGS__)

namespace vc {

namespace {

// 3.1.0: packed chunk positions are 1/64 of a block away from the chunk's corner.
constexpr float kChunkVertexScale = 1.0f / 64.0f;

const char* kWorldVs = R"(#version 300 es
layout(location = 0) in vec3 a_pos;
layout(location = 1) in vec2 a_uv;
layout(location = 2) in float a_light;
layout(location = 3) in float a_block;
uniform mat4 u_mvp;
uniform mat4 u_lightMvp;
uniform vec3 u_cam;
uniform float u_wave;
uniform float u_waveTime;
// 3.1.0: chunk vertices are packed (1/64 block, relative to the chunk corner); dynamic geometry sets 1 and 0.
uniform vec3 u_posScale;
uniform vec3 u_posOffset;
out vec2 v_uv;
out float v_light;
out float v_dist;
out float v_block;
out vec4 v_shadow;
out float v_kind;
out float v_burn;
out vec3 v_world;
void main() {
    // 1.5.5: the mesher marks swaying vertices (leaves, plant tops) and water surfaces in a_block.
    float kindAll = floor(a_block * 0.5);
    float burn = floor(kindAll * 0.25);  // 4.0.0: + 4 burnt, + 8 burning inside, + 12 ash
    float kind = kindAll - 4.0 * burn;
    vec3 p = a_pos * u_posScale + u_posOffset;
    if (u_wave > 0.0 && kind > 0.5) {
        float ph = u_waveTime * 1.7 + p.x * 0.55 + p.z * 0.45 + p.y * 0.3;
        if (kind < 1.5) {
            p.x += sin(ph) * 0.045 * u_wave;
            p.z += cos(ph * 0.8 + 1.3) * 0.04 * u_wave;
        } else {
            p.y += (sin(ph * 0.9) * 0.5 - 0.5) * 0.06 * u_wave;
        }
    }
    gl_Position = u_mvp * vec4(p, 1.0);
    v_uv = a_uv;
    v_light = a_light;
    v_block = a_block - 2.0 * kindAll;
    v_dist = length(p.xz - u_cam.xz);
    v_shadow = u_lightMvp * vec4(p, 1.0);
    v_kind = kind;
    v_burn = burn;
    v_world = p;
})";

// The shadow pass: depth from the sun, leaves and glass cut out like in the world shader.
const char* kShadowVs = R"(#version 300 es
layout(location = 0) in vec3 a_pos;
layout(location = 1) in vec2 a_uv;
layout(location = 3) in float a_block;
uniform mat4 u_lightMvp;
uniform float u_wave;
uniform float u_waveTime;
uniform vec3 u_posScale;
uniform vec3 u_posOffset;
out vec2 v_uv;
void main() {
    float kind = floor(a_block * 0.5);
    vec3 p = a_pos * u_posScale + u_posOffset;
    if (u_wave > 0.0 && kind > 0.5 && kind < 1.5) {
        float ph = u_waveTime * 1.7 + p.x * 0.55 + p.z * 0.45 + p.y * 0.3;
        p.x += sin(ph) * 0.045 * u_wave;
        p.z += cos(ph * 0.8 + 1.3) * 0.04 * u_wave;
    }
    gl_Position = u_lightMvp * vec4(p, 1.0);
    v_uv = a_uv;
})";

const char* kShadowFs = R"(#version 300 es
precision mediump float;
uniform sampler2D u_atlas;
uniform float u_alphaTest;
in vec2 v_uv;
out vec4 o_color;
void main() {
    if (u_alphaTest > 0.5 && texture(u_atlas, v_uv).a < 0.5) discard;
    o_color = vec4(1.0);
})";

const char* kUiVs = R"(#version 300 es
layout(location = 0) in vec3 a_pos;
layout(location = 1) in vec2 a_uv;
layout(location = 2) in vec4 a_color;
uniform mat4 u_proj;
out vec2 v_uv;
out vec4 v_color;
void main() {
    gl_Position = u_proj * vec4(a_pos, 1.0);
    v_uv = a_uv;
    v_color = a_color;
})";

const char* kUiFs = R"(#version 300 es
precision mediump float;
uniform sampler2D u_atlas;
uniform bool u_useTex;
in vec2 v_uv;
in vec4 v_color;
out vec4 o_color;
void main() {
    o_color = u_useTex ? texture(u_atlas, v_uv) * v_color : v_color;
})";

struct UiVertex {
    float x, y, z, u, v, r, g, b, a;
};


GLuint compile(GLenum type, const char* src) {
    GLuint s = glCreateShader(type);
    glShaderSource(s, 1, &src, nullptr);
    glCompileShader(s);
    GLint ok = 0;
    glGetShaderiv(s, GL_COMPILE_STATUS, &ok);
    if (!ok) {
        char log[1024];
        glGetShaderInfoLog(s, sizeof log, nullptr, log);
        LOGE("shader compile failed: %s", log);
    }
    return s;
}

GLuint link(const char* vs, const char* fs) {
    GLuint p = glCreateProgram();
    GLuint v = compile(GL_VERTEX_SHADER, vs), f = compile(GL_FRAGMENT_SHADER, fs);
    glAttachShader(p, v);
    glAttachShader(p, f);
    glLinkProgram(p);
    glDeleteShader(v);
    glDeleteShader(f);
    GLint ok = 0;
    glGetProgramiv(p, GL_LINK_STATUS, &ok);
    if (!ok) {
        char log[1024];
        glGetProgramInfoLog(p, sizeof log, nullptr, log);
        LOGE("program link failed: %s", log);
        return 0;
    }
    return p;
}

void setupUiVao(GLuint vao, GLuint vbo) {
    glBindVertexArray(vao);
    glBindBuffer(GL_ARRAY_BUFFER, vbo);
    glEnableVertexAttribArray(0);
    glVertexAttribPointer(0, 3, GL_FLOAT, GL_FALSE, sizeof(UiVertex), (void*)offsetof(UiVertex, x));
    glEnableVertexAttribArray(1);
    glVertexAttribPointer(1, 2, GL_FLOAT, GL_FALSE, sizeof(UiVertex), (void*)offsetof(UiVertex, u));
    glEnableVertexAttribArray(2);
    glVertexAttribPointer(2, 4, GL_FLOAT, GL_FALSE, sizeof(UiVertex), (void*)offsetof(UiVertex, r));
}

// A box of the world seen from the sun: x/y across, depth along the sunlight.
Mat4 sunMatrix(const Vec3& centre, const Vec3& sunDir, float radius, float depth) {
    Mat4 o = Mat4::identity();
    o.m[0] = 1 / radius;
    o.m[5] = 1 / radius;
    o.m[10] = -2 / (2 * depth);
    o.m[14] = -1;  // near 0, far 2 * depth
    return o * Mat4::lookDir(centre + sunDir * depth, sunDir * -1.0f, Vec3(0, 0, 1));
}

}  // namespace

bool Renderer::setShader(GraphicsMode mode, const ShaderProfile& profile) {
    GLuint prog = 0;
    bool custom = false;
    // 2.8.0 preview: the shaders are files in the VC language (vc/shaders/), the ones in the code stay as the fallback.
    const char* vs = vcShaderSource("world.vsh", kWorldVs);
    if (mode == GraphicsMode::Enhanced && !profile.fragment.empty()) custom = (prog = link(vs, profile.fragment.c_str())) != 0;
    if (!prog) prog = link(vs, mode == GraphicsMode::Enhanced ? vcShaderSource("vibrant_world.fsh", kVibrantWorldFs) : vcShaderSource("classic_world.fsh", kClassicWorldFs));
    if (!prog) prog = link(kWorldVs, mode == GraphicsMode::Enhanced ? kVibrantWorldFs : kClassicWorldFs);
    if (!prog) prog = link(kWorldVs, kClassicWorldFs);  // never without a world shader
    if (!prog) return false;
    if (worldProg_) glDeleteProgram(worldProg_);
    worldProg_ = prog;
    uMvp_ = glGetUniformLocation(worldProg_, "u_mvp");
    uCamPos_ = glGetUniformLocation(worldProg_, "u_cam");
    uFogColor_ = glGetUniformLocation(worldProg_, "u_fogColor");
    uFogRange_ = glGetUniformLocation(worldProg_, "u_fogRange");
    uAlpha_ = glGetUniformLocation(worldProg_, "u_alpha");
    uBrightness_ = glGetUniformLocation(worldProg_, "u_brightness");
    uTime_ = glGetUniformLocation(worldProg_, "u_time");
    uScreen_ = glGetUniformLocation(worldProg_, "u_screen");
    glUseProgram(worldProg_);
    glUniform1f(glGetUniformLocation(worldProg_, "u_saturation"), profile.saturation);
    glUniform1f(glGetUniformLocation(worldProg_, "u_contrast"), profile.contrast);
    glUniform1f(glGetUniformLocation(worldProg_, "u_warmth"), profile.warmth);
    glUniform1f(glGetUniformLocation(worldProg_, "u_vignette"), profile.vignette);
    glUniform1f(glGetUniformLocation(worldProg_, "u_glow"), profile.glow);
    glUniform3f(glGetUniformLocation(worldProg_, "u_shade"), profile.shade[0], profile.shade[1], profile.shade[2]);
    glUniform1f(glGetUniformLocation(worldProg_, "u_fogStrength"), profile.fogStrength);
    glUniform1i(glGetUniformLocation(worldProg_, "u_atlas"), 0);
    glUniform1i(glGetUniformLocation(worldProg_, "u_shadowMap"), 1);
    uLightMvp_ = glGetUniformLocation(worldProg_, "u_lightMvp");
    uWave_ = glGetUniformLocation(worldProg_, "u_wave");
    uWaveTime_ = glGetUniformLocation(worldProg_, "u_waveTime");
    uPosScale_ = glGetUniformLocation(worldProg_, "u_posScale");
    uPosOffset_ = glGetUniformLocation(worldProg_, "u_posOffset");
    uShadowStrength_ = glGetUniformLocation(worldProg_, "u_shadowStrength");
    uHandLight_ = glGetUniformLocation(worldProg_, "u_handLight");
    glUniform4f(uHandLight_, 0, 0, 0, 0);
    glUniform1f(uWave_, 0);
    glUniform1f(uShadowStrength_, 0);
    glUniformMatrix4fv(uLightMvp_, 1, GL_FALSE, Mat4::identity().m);
    enhanced_ = mode == GraphicsMode::Enhanced;
    std::copy(profile.fogTint, profile.fogTint + 3, fogTint_);
    return custom || profile.fragment.empty() || mode == GraphicsMode::Classic;
}

bool Renderer::init() {
    uiProg_ = link(kUiVs, kUiFs);
    shadowProg_ = link(kShadowVs, kShadowFs);  // 0 on a phone without it: no shadows, nothing else changes
    if (shadowProg_) {
        uShadowLightMvp_ = glGetUniformLocation(shadowProg_, "u_lightMvp");
        uShadowWave_ = glGetUniformLocation(shadowProg_, "u_wave");
        uShadowWaveTime_ = glGetUniformLocation(shadowProg_, "u_waveTime");
        uShadowPosScale_ = glGetUniformLocation(shadowProg_, "u_posScale");
        uShadowPosOffset_ = glGetUniformLocation(shadowProg_, "u_posOffset");
        uShadowAlphaTest_ = glGetUniformLocation(shadowProg_, "u_alphaTest");
        glUseProgram(shadowProg_);
        glUniform1i(glGetUniformLocation(shadowProg_, "u_atlas"), 0);
    }
    if (!uiProg_ || !setShader(GraphicsMode::Enhanced, ShaderProfile{})) return false;
    uUiProj_ = glGetUniformLocation(uiProg_, "u_proj");
    uUiUseTex_ = glGetUniformLocation(uiProg_, "u_useTex");

    glGenVertexArrays(1, &uiVao_);
    glGenBuffers(1, &uiVbo_);
    setupUiVao(uiVao_, uiVbo_);
    glGenVertexArrays(1, &lineVao_);
    glGenBuffers(1, &lineVbo_);
    setupUiVao(lineVao_, lineVbo_);
    glBindVertexArray(0);

    glEnable(GL_DEPTH_TEST);
    glEnable(GL_CULL_FACE);
    glCullFace(GL_BACK);
    glFrontFace(GL_CCW);
    return true;
}

void Renderer::shutdown() {
    clearMeshes();
    clearFarMeshes();
    if (pvFbo_) glDeleteFramebuffers(1, &pvFbo_);
    if (pvTex_) glDeleteTextures(1, &pvTex_);
    if (pvDepth_) glDeleteRenderbuffers(1, &pvDepth_);
    if (pvVao_) glDeleteVertexArrays(1, &pvVao_);
    if (pvVbo_) glDeleteBuffers(1, &pvVbo_);
    pvFbo_ = pvTex_ = pvDepth_ = pvVao_ = pvVbo_ = pvProg_ = 0;
    pvOk_ = pvTried_ = false;
    pvW_ = pvH_ = 0;
    if (atlas_) glDeleteTextures(1, &atlas_);
    if (shadowTex_) glDeleteTextures(1, &shadowTex_);
    if (shadowFbo_) glDeleteFramebuffers(1, &shadowFbo_);
    shadowTex_ = shadowFbo_ = 0;
    if (gui_) glDeleteTextures(1, &gui_);
    if (skin_) glDeleteTextures(1, &skin_);
    if (skinAtlas_) glDeleteTextures(1, &skinAtlas_);
    if (map_) glDeleteTextures(1, &map_);
    if (logo_) glDeleteTextures(1, &logo_);
    if (crackTex_) glDeleteTextures(1, &crackTex_);
    crackTex_ = 0;
    for (GLuint& t : remoteSkins_) {
        if (t) glDeleteTextures(1, &t);
        t = 0;
    }
    if (modelVao_) glDeleteVertexArrays(1, &modelVao_);
    if (modelVbo_) glDeleteBuffers(1, &modelVbo_);
    skin_ = skinAtlas_ = map_ = logo_ = modelVao_ = modelVbo_ = 0;
    if (worldProg_) glDeleteProgram(worldProg_);
    if (uiProg_) glDeleteProgram(uiProg_);
    glDeleteVertexArrays(1, &uiVao_);
    glDeleteBuffers(1, &uiVbo_);
    glDeleteVertexArrays(1, &lineVao_);
    glDeleteBuffers(1, &lineVbo_);
    atlas_ = gui_ = worldProg_ = uiProg_ = uiVao_ = uiVbo_ = lineVao_ = lineVbo_ = 0;
}

void Renderer::resize(int width, int height) {
    width_ = width > 0 ? width : 1;
    height_ = height > 0 ? height : 1;
    glViewport(0, 0, width_, height_);
}

void Renderer::setAtlas(const std::vector<uint8_t>& rgba, int size) {
    if (!atlas_) glGenTextures(1, &atlas_);
    glBindTexture(GL_TEXTURE_2D, atlas_);
    glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA, size, size, 0, GL_RGBA, GL_UNSIGNED_BYTE, rgba.data());
    atlasSize_ = size;
    // Nearest filtering keeps the crisp pixel-art look.
    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_NEAREST);
    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_NEAREST);
    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
}

void Renderer::updateAtlasTile(int tile, const uint8_t* rgba16) {
    if (!atlas_ || atlasSize_ <= 0) return;
    const int t = atlasSize_ / kAtlasCols;
    std::vector<uint8_t> px((size_t)t * t * 4);
    for (int y = 0; y < t; ++y)
        for (int x = 0; x < t; ++x)
            std::memcpy(&px[((size_t)y * t + x) * 4], rgba16 + ((y * 16 / t) * 16 + x * 16 / t) * 4, 4);
    glBindTexture(GL_TEXTURE_2D, atlas_);
    glTexSubImage2D(GL_TEXTURE_2D, 0, (tile % kAtlasCols) * t, (tile / kAtlasCols) * t, t, t, GL_RGBA, GL_UNSIGNED_BYTE, px.data());
}

void Renderer::uploadPart(GpuMesh& m, int part, const std::vector<Vertex>& verts, int cx, int cz) {
    // 3.1.0 performance: the chunk's own corner is the origin, so a position fits in 16 bits at 1/64 block.
    const float ox = (float)(cx * kChunkSize), oz = (float)(cz * kChunkSize);
    m.origin = Vec3(ox, 0.0f, oz);
    if (!m.vao[part]) {
        glGenVertexArrays(1, &m.vao[part]);
        glGenBuffers(1, &m.vbo[part]);
        glGenBuffers(1, &m.ibo[part]);
        glBindVertexArray(m.vao[part]);
        glBindBuffer(GL_ARRAY_BUFFER, m.vbo[part]);
        glEnableVertexAttribArray(0);
        glVertexAttribPointer(0, 3, GL_SHORT, GL_FALSE, sizeof(ChunkVertex), (void*)offsetof(ChunkVertex, x));
        glEnableVertexAttribArray(1);
        glVertexAttribPointer(1, 2, GL_UNSIGNED_SHORT, GL_TRUE, sizeof(ChunkVertex), (void*)offsetof(ChunkVertex, u));
        glEnableVertexAttribArray(2);
        glVertexAttribPointer(2, 1, GL_UNSIGNED_SHORT, GL_TRUE, sizeof(ChunkVertex), (void*)offsetof(ChunkVertex, light));
        glEnableVertexAttribArray(3);
        glVertexAttribPointer(3, 1, GL_FLOAT, GL_FALSE, sizeof(ChunkVertex), (void*)offsetof(ChunkVertex, block));
        glBindBuffer(GL_ELEMENT_ARRAY_BUFFER, m.ibo[part]);
    }
    // 3.1.0 performance: the mesher writes every quad as six 28-byte vertices. Here they become packed
    // 16-byte vertices, and identical corners are merged with an index buffer pointing at them: four
    // vertices per face instead of six, 16 bytes instead of 28. The same triangles and the same look.
    std::vector<ChunkVertex> packed;
    std::vector<uint32_t> indices;
    packed.reserve(verts.size());
    indices.reserve(verts.size());
    std::unordered_map<uint64_t, uint32_t> seen;
    seen.reserve(verts.size() / 2 + 16);
    auto clamp01 = [](float v) { return v < 0 ? 0.0f : v > 1.0f ? 1.0f : v; };
    for (const Vertex& v : verts) {
        ChunkVertex pv;
        pv.x = (int16_t)std::lround((v.x - ox) * 64.0f);
        pv.y = (int16_t)std::lround(v.y * 64.0f);
        pv.z = (int16_t)std::lround((v.z - oz) * 64.0f);
        pv.u = (uint16_t)std::lround(clamp01(v.u) * 65535.0f);
        pv.v = (uint16_t)std::lround(clamp01(v.v) * 65535.0f);
        pv.light = (uint16_t)std::lround(clamp01(v.light) * 65535.0f);
        pv.block = v.block;
        const uint8_t* b = reinterpret_cast<const uint8_t*>(&pv);
        uint64_t h = 1469598103934665603ull;
        for (size_t i = 0; i < sizeof(ChunkVertex); ++i) h = (h ^ b[i]) * 1099511628211ull;
        uint32_t index = 0;
        auto it = seen.find(h);
        if (it != seen.end() && std::memcmp(&packed[it->second], &pv, sizeof(ChunkVertex)) == 0) {
            index = it->second;
        } else {
            index = (uint32_t)packed.size();
            packed.push_back(pv);
            if (it == seen.end()) seen.emplace(h, index);
        }
        indices.push_back(index);
    }
    glBindBuffer(GL_ARRAY_BUFFER, m.vbo[part]);
    glBufferData(GL_ARRAY_BUFFER, packed.size() * sizeof(ChunkVertex), packed.data(), GL_STATIC_DRAW);
    glBindVertexArray(m.vao[part]);
    glBindBuffer(GL_ELEMENT_ARRAY_BUFFER, m.ibo[part]);
    glBufferData(GL_ELEMENT_ARRAY_BUFFER, indices.size() * sizeof(uint32_t), indices.data(), GL_STATIC_DRAW);
    glBindVertexArray(0);
    m.count[part] = (GLsizei)indices.size();
    m.vcount[part] = (GLsizei)packed.size();
    shadowValid_ = false;  // the shadow map was built from the old mesh
}

void Renderer::freeMesh(GpuMesh& m) {
    for (int i = 0; i < 3; ++i) {
        if (m.vao[i]) glDeleteVertexArrays(1, &m.vao[i]);
        if (m.vbo[i]) glDeleteBuffers(1, &m.vbo[i]);
        if (m.ibo[i]) glDeleteBuffers(1, &m.ibo[i]);
    }
    m = {};
}

std::string Renderer::gpuName() const {
    const GLubyte* r = glGetString(GL_RENDERER);
    return r ? std::string((const char*)r) : std::string();
}

int Renderer::updateMeshes(World& world, int budget) {
    int built = 0;
    // 2.6.0: nearest to the player first.
    std::vector<std::pair<float, decltype(&*world.chunks().begin())>> dirty;
    for (auto& kv : world.chunks()) {
        if (!kv.second->dirty || !canMesh(world, kv.second->cx, kv.second->cz)) continue;
        if (asyncInflight_.count(kv.first)) continue;  // the background thread has it
        const float dx = kv.second->cx * 16 + 8 - meshFocusX_, dz = kv.second->cz * 16 + 8 - meshFocusZ_;
        dirty.push_back({dx * dx + dz * dz, &kv});
    }
    std::sort(dirty.begin(), dirty.end(), [](const auto& a, const auto& b) { return a.first < b.first; });
    for (auto& [dist, kv] : dirty) {
        if (built >= budget) break;
        auto& key = kv->first;
        auto& chunk = kv->second;
        buildChunkMesh(world, *chunk, scratch_);
        GpuMesh& m = meshes_[key];
        uploadPart(m, 0, scratch_.opaque, chunk->cx, chunk->cz);
        uploadPart(m, 1, scratch_.translucent, chunk->cx, chunk->cz);
        uploadPart(m, 2, scratch_.portal, chunk->cx, chunk->cz);
        chunk->dirty = false;
        ++built;
    }
    glBindVertexArray(0);
    return built;
}

// 3.0.3: meshes built on a background thread (see AsyncMesh.h). Per call: first the finished ones go to the GPU
// (a few per call, so a burst of results never makes one long frame), then new chunks are handed to the thread,
// edited chunks (they already have a mesh on screen) before new terrain, nearest first.
int Renderer::updateMeshesAsync(World& world, int maxUploads, int maxInflight) {
    if (!async_.available()) asyncInflight_.clear();  // a thread that failed may have lost jobs: nothing waits for them now
    if (!async_.available() || meshSrc_ != &meshes_) return updateMeshes(world, 1);
    // A job that never comes back (a hung thread): after 6 s give the thread up and mesh on the game thread again.
    const auto now = std::chrono::steady_clock::now();
    if (async_.inflight() == 0) asyncSince_ = now;
    else if (now - asyncSince_ > std::chrono::seconds(6)) {
        cancelAsync();
        return updateMeshes(world, 1);
    }
    int uploaded = 0;
    AsyncMesher::Result r;
    while (uploaded < maxUploads && async_.poll(r)) {
        asyncInflight_.erase(r.key);
        asyncSince_ = now;
        const int cx = (int)(r.key >> 32), cz = (int32_t)(uint32_t)r.key;
        Chunk* c = world.getChunk(cx, cz);
        if (!c || c->uid != r.chunkUid) continue;  // unloaded (or replaced) while it was being built
        GpuMesh& m = meshes_[r.key];
        uploadPart(m, 0, r.mesh.opaque, cx, cz);
        uploadPart(m, 1, r.mesh.translucent, cx, cz);
        uploadPart(m, 2, r.mesh.portal, cx, cz);
        if (c->dirty.rev == r.rev) c->dirty.value = false;  // touched again while it was built: stays dirty, builds again
        ++uploaded;
    }
    if (async_.inflight() < maxInflight) {
        struct Cand {
            float key;
            Chunk* chunk;
        };
        std::vector<Cand> cands;
        for (auto& kv : world.chunks()) {
            Chunk* c = kv.second.get();
            if (!c->dirty || asyncInflight_.count(kv.first) || !canMesh(world, c->cx, c->cz)) continue;
            const float dx = c->cx * 16 + 8 - meshFocusX_, dz = c->cz * 16 + 8 - meshFocusZ_;
            cands.push_back({dx * dx + dz * dz + (meshes_.count(kv.first) ? 0.0f : 1e7f), c});
        }
        std::sort(cands.begin(), cands.end(), [](const Cand& a, const Cand& b) { return a.key < b.key; });
        for (const Cand& cd : cands) {
            if (async_.inflight() >= maxInflight) break;
            const int64_t key = ((int64_t)cd.chunk->cx << 32) | (uint32_t)cd.chunk->cz;
            if (async_.submit(world, *cd.chunk, g_meshSolidLeaves)) {
                asyncInflight_.insert(key);
            } else if (!async_.available()) {
                break;
            } else {
                // Could not be handed over (a lot of liquid in motion): build this one right here, as before.
                buildChunkMesh(world, *cd.chunk, scratch_);
                GpuMesh& m = meshes_[key];
                uploadPart(m, 0, scratch_.opaque, cd.chunk->cx, cd.chunk->cz);
                uploadPart(m, 1, scratch_.translucent, cd.chunk->cx, cd.chunk->cz);
                uploadPart(m, 2, scratch_.portal, cd.chunk->cx, cd.chunk->cz);
                cd.chunk->dirty = false;
                break;
            }
        }
    }
    glBindVertexArray(0);
    return uploaded;
}

void Renderer::clearMeshes() {
    cancelAsync();
    shadowValid_ = false;
    for (auto& [k, m] : meshes_) freeMesh(m);
    meshes_.clear();
}

void Renderer::dropUnloadedMeshes(const World& world) {
    for (auto it = meshes_.begin(); it != meshes_.end();) {
        if (!world.chunks().count(it->first)) {
            freeMesh(it->second);
            it = meshes_.erase(it);
        } else {
            ++it;
        }
    }
}

void Renderer::setGuiTexture(const std::vector<uint8_t>& rgba, int width, int height) {
    if (!gui_) glGenTextures(1, &gui_);
    glBindTexture(GL_TEXTURE_2D, gui_);
    glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA, width, height, 0, GL_RGBA, GL_UNSIGNED_BYTE, rgba.data());
    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_NEAREST);
    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_NEAREST);
    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
}

namespace {
void uploadNearest(GLuint& tex, const std::vector<uint8_t>& rgba, int w, int h) {
    if (!tex) glGenTextures(1, &tex);
    glBindTexture(GL_TEXTURE_2D, tex);
    glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA, w, h, 0, GL_RGBA, GL_UNSIGNED_BYTE, rgba.data());
    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_NEAREST);
    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_NEAREST);
    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
}
}  // namespace

void Renderer::setPlayerSkin(const std::vector<uint8_t>& rgba) { uploadNearest(skin_, rgba, 64, 64); }

void Renderer::setSkinAtlas(const std::vector<uint8_t>& rgba, int width, int height) {
    uploadNearest(skinAtlas_, rgba, width, height);
}

void Renderer::setMapTexture(const std::vector<uint8_t>& rgba, int width, int height) {
    uploadNearest(map_, rgba, width, height);
}

void Renderer::setLogoTexture(const std::vector<uint8_t>& rgba, int width, int height) {
    uploadNearest(logo_, rgba, width, height);
}

void Renderer::setRemoteSkin(int slot, const std::vector<uint8_t>& rgba) {
    if (slot >= 0 && slot < kRemoteSkins && rgba.size() == 64 * 64 * 4) uploadNearest(remoteSkins_[slot], rgba, 64, 64);
}

void Renderer::drawPlayerModel(const PlayerPose& pose, int remoteSkin) {
    GLuint tex = remoteSkin >= 0 && remoteSkin < kRemoteSkins && remoteSkins_[remoteSkin] ? remoteSkins_[remoteSkin] : skin_;
    if (tex) drawDynamic(buildPlayerModel(pose), tex);
}

void Renderer::drawParticles(const std::vector<Vertex>& verts) {
    if (!verts.empty()) drawDynamic(verts, atlas_);
}

void Renderer::drawFirstPerson(const std::vector<Vertex>& skinVerts, const std::vector<Vertex>& atlasVerts) {
    if (skinVerts.empty() && atlasVerts.empty()) return;
    glClear(GL_DEPTH_BUFFER_BIT);
    // A fixed field of view: the hand keeps its size whatever the FOV setting is.
    Mat4 proj = Mat4::perspective(70 * kPi / 180, (float)width_ / std::max(1, height_), 0.02f, 10.0f);
    glUseProgram(worldProg_);
    glUniform3f(uCamPos_, 0, 0, 0);
    glUniform2f(uFogRange_, 1000, 2000);  // no fog on the hand
    glUniform1f(uShadowStrength_, 0);  // the hand lives in its own space: no sun shadows, no swaying
    glUniform4f(uHandLight_, 0, 0, 0, 0);
    glUniform1f(uWave_, 0);
    if (skin_ && !skinVerts.empty()) drawDynamic(skinVerts, skin_, &proj);
    if (!atlasVerts.empty()) drawDynamic(atlasVerts, atlas_, &proj);
}

void Renderer::drawDynamic(const std::vector<Vertex>& verts, GLuint texture, const Mat4* mvp) {
    if (!modelVao_) {
        glGenVertexArrays(1, &modelVao_);
        glGenBuffers(1, &modelVbo_);
        glBindVertexArray(modelVao_);
        glBindBuffer(GL_ARRAY_BUFFER, modelVbo_);
        glEnableVertexAttribArray(0);
        glVertexAttribPointer(0, 3, GL_FLOAT, GL_FALSE, sizeof(Vertex), (void*)offsetof(Vertex, x));
        glEnableVertexAttribArray(1);
        glVertexAttribPointer(1, 2, GL_FLOAT, GL_FALSE, sizeof(Vertex), (void*)offsetof(Vertex, u));
        glEnableVertexAttribArray(2);
        glVertexAttribPointer(2, 1, GL_FLOAT, GL_FALSE, sizeof(Vertex), (void*)offsetof(Vertex, light));
        glEnableVertexAttribArray(3);
        glVertexAttribPointer(3, 1, GL_FLOAT, GL_FALSE, sizeof(Vertex), (void*)offsetof(Vertex, block));
    }
    glUseProgram(worldProg_);
    glUniform3f(uPosScale_, 1, 1, 1);
    glUniform3f(uPosOffset_, 0, 0, 0);
    glUniformMatrix4fv(uMvp_, 1, GL_FALSE, mvp ? mvp->m : lastMvp_.m);
    glUniform1f(uAlpha_, 1.0f);  // alpha-tested: transparent pixels are skipped
    glActiveTexture(GL_TEXTURE0);
    glBindTexture(GL_TEXTURE_2D, texture);
    streamDraw(verts);
}

void Renderer::streamDraw(const std::vector<Vertex>& verts) {
    if (verts.empty()) return;
    if (!modelVao_) {
        glGenVertexArrays(1, &modelVao_);
        glGenBuffers(1, &modelVbo_);
        glBindVertexArray(modelVao_);
        glBindBuffer(GL_ARRAY_BUFFER, modelVbo_);
        glEnableVertexAttribArray(0);
        glVertexAttribPointer(0, 3, GL_FLOAT, GL_FALSE, sizeof(Vertex), (void*)offsetof(Vertex, x));
        glEnableVertexAttribArray(1);
        glVertexAttribPointer(1, 2, GL_FLOAT, GL_FALSE, sizeof(Vertex), (void*)offsetof(Vertex, u));
        glEnableVertexAttribArray(2);
        glVertexAttribPointer(2, 1, GL_FLOAT, GL_FALSE, sizeof(Vertex), (void*)offsetof(Vertex, light));
        glEnableVertexAttribArray(3);
        glVertexAttribPointer(3, 1, GL_FLOAT, GL_FALSE, sizeof(Vertex), (void*)offsetof(Vertex, block));
    }
    glBindVertexArray(modelVao_);
    glBindBuffer(GL_ARRAY_BUFFER, modelVbo_);
    glBufferData(GL_ARRAY_BUFFER, verts.size() * sizeof(Vertex), verts.data(), GL_STREAM_DRAW);
    glDisable(GL_CULL_FACE);
    glDrawArrays(GL_TRIANGLES, 0, (GLsizei)verts.size());
    glEnable(GL_CULL_FACE);
    glBindVertexArray(0);
}

void Renderer::drawShadowMap(const Mat4& lightMvp, const Vec3& centre, float wave) {
    if (!shadowFbo_) {
        glGenTextures(1, &shadowTex_);
        glBindTexture(GL_TEXTURE_2D, shadowTex_);
        glTexImage2D(GL_TEXTURE_2D, 0, GL_DEPTH_COMPONENT24, kShadowSize, kShadowSize, 0, GL_DEPTH_COMPONENT, GL_UNSIGNED_INT, nullptr);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_LINEAR);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_LINEAR);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_COMPARE_MODE, GL_COMPARE_REF_TO_TEXTURE);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_COMPARE_FUNC, GL_LEQUAL);
        glGenFramebuffers(1, &shadowFbo_);
        glBindFramebuffer(GL_FRAMEBUFFER, shadowFbo_);
        glFramebufferTexture2D(GL_FRAMEBUFFER, GL_DEPTH_ATTACHMENT, GL_TEXTURE_2D, shadowTex_, 0);
        GLenum none = GL_NONE;
        glDrawBuffers(1, &none);
        if (glCheckFramebufferStatus(GL_FRAMEBUFFER) != GL_FRAMEBUFFER_COMPLETE) {
            LOGE("shadow framebuffer incomplete: shadows off");
            glBindFramebuffer(GL_FRAMEBUFFER, 0);
            glDeleteProgram(shadowProg_);
            shadowProg_ = 0;
            return;
        }
    }
    glBindFramebuffer(GL_FRAMEBUFFER, shadowFbo_);
    glViewport(0, 0, kShadowSize, kShadowSize);
    glClear(GL_DEPTH_BUFFER_BIT);
    glUseProgram(shadowProg_);
    glUniform3f(uShadowPosScale_, 1, 1, 1);
    glUniform3f(uShadowPosOffset_, 0, 0, 0);
    glUniformMatrix4fv(uShadowLightMvp_, 1, GL_FALSE, lightMvp.m);
    glUniform1f(uShadowWave_, wave);
    glUniform1f(uShadowWaveTime_, shaderTime_);
    glUniform1f(uShadowAlphaTest_, 1);
    glActiveTexture(GL_TEXTURE0);
    glBindTexture(GL_TEXTURE_2D, atlas_);
    glDisable(GL_CULL_FACE);  // thin leaves and plants cast shadows from both sides
    glEnable(GL_POLYGON_OFFSET_FILL);
    glPolygonOffset(2.0f, 4.0f);
    const float reach = kShadowRadius * 1.5f + 16;
    // 3.1.0 performance: the light's own box as six planes. The old pass drew every chunk within 76 blocks
    // in all directions, which was more geometry than the visible world: chunks behind the player, below
    // the ground and outside the box all went through the depth pass for nothing.
    float lp[6][4];
    {
        const float* q = lightMvp.m;
        for (int r = 0; r < 4; ++r) {
            lp[0][r] = q[3 + 4 * r] + q[0 + 4 * r];
            lp[1][r] = q[3 + 4 * r] - q[0 + 4 * r];
            lp[2][r] = q[3 + 4 * r] + q[1 + 4 * r];
            lp[3][r] = q[3 + 4 * r] - q[1 + 4 * r];
            lp[4][r] = q[3 + 4 * r] + q[2 + 4 * r];
            lp[5][r] = q[3 + 4 * r] - q[2 + 4 * r];
        }
    }
    for (auto& [key, m] : meshes_) {
        const int cx = (int)(key >> 32), cz = (int32_t)(uint32_t)key;
        const float dx = cx * kChunkSize + 8.0f - centre.x, dz = cz * kChunkSize + 8.0f - centre.z;
        if (!m.count[0] || dx * dx + dz * dz >= reach * reach) continue;
        const float x0 = cx * kChunkSize - 1.0f, x1 = x0 + kChunkSize + 2.0f;
        const float z0 = cz * kChunkSize - 1.0f, z1 = z0 + kChunkSize + 2.0f;
        const float y0 = -1.0f, y1 = (float)kChunkHeight + 1.0f;
        bool outside = false;
        for (int i = 0; i < 6 && !outside; ++i) {
            const float* a = lp[i];
            const float px = a[0] >= 0 ? x1 : x0, py = a[1] >= 0 ? y1 : y0, pz = a[2] >= 0 ? z1 : z0;
            outside = a[0] * px + a[1] * py + a[2] * pz + a[3] < 0;
        }
        if (outside) continue;
        glBindVertexArray(m.vao[0]);
        glUniform3f(uShadowPosScale_, kChunkVertexScale, kChunkVertexScale, kChunkVertexScale);
        glUniform3f(uShadowPosOffset_, m.origin.x, m.origin.y, m.origin.z);
        glDrawElements(GL_TRIANGLES, m.count[0], GL_UNSIGNED_INT, 0);
        ++stats_.shadowDraws;
        stats_.tris += m.count[0] / 3;
        stats_.verts += m.vcount[0];
        stats_.bytes += (long long)m.vcount[0] * (long long)sizeof(ChunkVertex);
    }
    if (!casters_.empty()) {
        // Players and mobs: their skins have see-through parts, so no alpha test.
        glUniform1f(uShadowAlphaTest_, 0);
        glUniform1f(uShadowWave_, 0);
        glUniform3f(uShadowPosScale_, 1, 1, 1);
        glUniform3f(uShadowPosOffset_, 0, 0, 0);
        streamDraw(casters_);
        glDisable(GL_CULL_FACE);  // streamDraw turns it back on
    }
    glDisable(GL_POLYGON_OFFSET_FILL);
    glEnable(GL_CULL_FACE);
    glBindVertexArray(0);
    glBindFramebuffer(GL_FRAMEBUFFER, 0);
    glViewport(0, 0, width_, height_);
}

namespace {
// 3.0.2 test: the block-breaking crack pictures, style C (dark cracks with a light edge, chips falling out at the end).
// Ten stages side by side in a 160 x 16 strip, drawn by code, transparent except for the cracks.
std::vector<uint8_t> buildCrackStrip() {
    const int W = 160, H = 16;
    std::vector<uint8_t> img((size_t)W * H * 4, 0);
    uint32_t rng = 20260612u;
    auto rnd = [&](int n) { rng = rng * 1664525u + 1013904223u; return (int)((rng >> 16) % (uint32_t)n); };
    struct Px { int x, y, birth; };
    std::vector<Px> pts;
    auto walk = [&](int x, int y, int dx, int dy, int len, int birth0) {
        for (int i = 0; i < len; ++i) {
            pts.push_back({x, y, birth0 + i});
            const int r = rnd(6);
            if (r == 0) dx = std::max(-1, std::min(1, dx + (rnd(2) ? 1 : -1)));
            if (r == 1) dy = std::max(-1, std::min(1, dy + (rnd(2) ? 1 : -1)));
            if (dx == 0 && dy == 0) dx = 1;
            // one step along x or y, so the crack stays a connected line of pixels
            if (rnd(2)) x += dx; else y += dy;
            if (x < 0 || x > 15 || y < 0 || y > 15) break;
        }
    };
    walk(8, 8, 1, 1, 34, 0);
    walk(8, 8, -1, -1, 26, 0);
    // 4.0 fix: the branches start from points of the main cracks only when those exist (pts[40] used to be read
    // past the end - the game crashed on the first block mined).
    auto from = [&](size_t i, int& x, int& y) {
        if (pts.empty()) return x = 8, y = 8, void();
        const Px& p = pts[std::min(i, pts.size() - 1)];
        x = p.x, y = p.y;
    };
    int bx, by;
    from(10, bx, by), walk(bx, by, 1, -1, 14, 10);
    from(22, bx, by), walk(bx, by, -1, 1, 12, 22);
    from(40, bx, by), walk(bx, by, 1, 1, 10, 6);
    walk(3, 12, 1, -1, 16, 12);
    walk(12, 3, -1, 1, 16, 18);
    walk(2, 3, 1, 1, 14, 24);
    walk(13, 13, -1, -1, 14, 30);
    std::vector<int> dark((size_t)16 * 16, 99);
    for (int stage = 0; stage < 10; ++stage) {
        const int reveal = (stage + 1) * 45 / 10 + 1;  // crack pixels with birth < reveal show
        auto put = [&](int x, int y, uint8_t r, uint8_t g, uint8_t b, uint8_t a) {
            if (x < 0 || x > 15 || y < 0 || y > 15) return;
            uint8_t* p = &img[((size_t)y * W + stage * 16 + x) * 4];
            p[0] = r, p[1] = g, p[2] = b, p[3] = a;
        };
        std::vector<char> on(256, 0);
        for (const Px& p : pts)
            if (p.birth < reveal) on[p.y * 16 + p.x] = 1;
        // light edge below and to the right of the crack: it looks like a cut with depth
        for (int y = 0; y < 16; ++y)
            for (int x = 0; x < 16; ++x)
                if (on[y * 16 + x]) {
                    if (x < 15 && !on[y * 16 + x + 1]) put(x + 1, y, 255, 255, 255, 70);
                    if (y < 15 && !on[(y + 1) * 16 + x]) put(x, y + 1, 255, 255, 255, 70);
                }
        // chips: from stage 7 on, little pieces next to the crack are gone (dark) with a light rim
        if (stage >= 6) {
            const int chips = (stage - 5) * 2;
            uint32_t seed = 7;
            for (int c = 0; c < chips; ++c) {
                seed = seed * 31 + 11;
                const Px& base = pts[(size_t)((seed & 0x7fff) % pts.size())];
                if (base.birth >= reveal) continue;
                const int cx = base.x + ((seed >> 3) & 1 ? 1 : -1), cy = base.y + ((seed >> 4) & 1 ? 1 : -1);
                for (int oy = 0; oy < 2; ++oy)
                    for (int ox = 0; ox < 2; ++ox)
                        if (cx + ox >= 0 && cx + ox < 15 && cy + oy >= 0 && cy + oy < 15 && !on[(cy + oy) * 16 + cx + ox]) put(cx + ox, cy + oy, 10, 10, 10, 170);
                put(cx + 2, cy, 255, 255, 255, 60);
            }
        }
        // 2.3.x: the lines are two pixels thick (a fat dark crack, readable on a phone screen)
        for (int y = 0; y < 16; ++y)
            for (int x = 0; x < 16; ++x)
                if (on[y * 16 + x]) {
                    if (x < 15 && !on[y * 16 + x + 1]) put(x + 1, y, 30, 30, 30, 200);
                    if (y > 0 && !on[(y - 1) * 16 + x]) put(x, y - 1, 30, 30, 30, 140);
                }
        for (int y = 0; y < 16; ++y)
            for (int x = 0; x < 16; ++x)
                if (on[y * 16 + x]) put(x, y, 8, 8, 8, 255);
    }
    return img;
}
}  // namespace

void Renderer::drawWorld(const Player& player, Dimension dim, const RayHit& selection, float breakProgress,
                         float renderDistance, float fovDegrees) {
    // Under water the fog turns blue and much denser; the Nether has thick red haze.
    const float waterFog[3] = {0.1f, 0.2f, 0.55f};
    const float lavaFog[3] = {0.8f, 0.25f, 0.0f};
    const float tarFog[3] = {0.04f, 0.03f, 0.06f};
    const float* netherFog = netherFog_;
    const float* fogColor = sky_;
    float fogStart = renderDistance * 0.6f, fogEnd = renderDistance;
    if (player.headInLava) {
        fogColor = lavaFog; fogStart = 0.0f; fogEnd = 3.0f;
    } else if (player.headInTar) {
        fogColor = tarFog; fogStart = 0.0f; fogEnd = 1.5f;
    } else if (player.headInWater) {
        fogColor = waterFog; fogStart = 2.0f; fogEnd = 16.0f;
    } else if (dim == Dimension::Nether) {
        fogColor = netherFog; fogStart = 8.0f; fogEnd = renderDistance * 0.75f;    } else if (dim == Dimension::Void) {
        fogColor = voidFog_; fogStart = 10.0f; fogEnd = renderDistance * 0.8f;
    } else {
        fogStart *= fogScale_ < 1 ? fogScale_ * 0.5f : 1.0f;
        fogEnd *= fogScale_;
    }
    if (enhanced_) glClearColor(fogColor[0] * fogTint_[0], fogColor[1] * fogTint_[1], fogColor[2] * fogTint_[2], 1);
    else glClearColor(fogColor[0], fogColor[1], fogColor[2], 1);
    glClear(GL_COLOR_BUFFER_BIT | GL_DEPTH_BUFFER_BIT);

    Vec3 eye = player.eye(), fwd = player.forward();
    Mat4 proj = Mat4::perspective(fovDegrees * kPi / 180.0f, (float)width_ / height_, 0.05f, renderDistance + 32);
    if (farPass_ && farClipOn_) {
        // The clip plane into eye space, with the same basis lookDir uses below.
        Vec3 f = fwd.normalized();
        Vec3 sd = cross(f, {0, 1, 0}).normalized();
        Vec3 u = cross(sd, f);
        const float ex = farClip_[0] * sd.x + farClip_[1] * sd.y + farClip_[2] * sd.z;
        const float ey = farClip_[0] * u.x + farClip_[1] * u.y + farClip_[2] * u.z;
        const float ez = -(farClip_[0] * f.x + farClip_[1] * f.y + farClip_[2] * f.z);
        const float ew = farClip_[3] + farClip_[0] * eye.x + farClip_[1] * eye.y + farClip_[2] * eye.z;
        proj = Mat4::obliqueNear(proj, ex, ey, ez, ew);
    }
    Mat4 mvp = proj * Mat4::lookDir(eye, fwd, {0, 1, 0});
    lastMvp_ = mvp;

    // 1.5.5 Enhanced: swaying leaves and rippling water, and the sun's shadows.
    shaderTime_ += 1.0f / 60;
    // 1.9.5: wind makes it stronger; a strong wind sways leaves even in Classic graphics.
    const float wave = std::max(enhanced_ && waves_ ? 1.0f : 0.0f, wind_ > 0.45f ? wind_ : 0.0f) * (1 + wind_ * 2.2f);
    const bool shadows = !farPass_ && enhanced_ && shadows_ && shadowProg_ && dim == Dimension::Overworld && sunStrength_ > 0.02f &&
                         !player.headInWater && !player.headInLava && !player.headInTar;
    stats_ = Stats{};
    stats_.shadowsOn = shadows;
    stats_.shadowSize = shadows ? kShadowSize : 0;
    Mat4 lightMvp = Mat4::identity();
    if (shadows) {
        const Vec3 centre(std::floor(eye.x), std::floor(eye.y), std::floor(eye.z));
        // 3.1.0 performance: the sun moves slowly and the box only follows the player, so a map rebuilt
        // every other frame is not visible. The matrix of the rebuild is reused, never a fresh one, or the
        // lookup would be out of step with the picture and the shadows would slide.
        if (!shadowValid_ || (shadowTick_++ & 1u) == 0u) {
            lastLightMvp_ = sunMatrix(centre, sunDir_, kShadowRadius, 96);
            drawShadowMap(lastLightMvp_, centre, wave);
            shadowValid_ = true;
        }
        lightMvp = lastLightMvp_;
    } else {
        shadowValid_ = false;
    }

    glUseProgram(worldProg_);
    glUniform3f(uPosScale_, 1, 1, 1);
    glUniform3f(uPosOffset_, 0, 0, 0);
    glUniform1f(uWave_, wave);
    glUniform1f(uWaveTime_, shaderTime_);
    glUniform1f(uShadowStrength_, shadows ? sunStrength_ : 0.0f);
    glUniform4f(uHandLight_, handLight_.x, handLight_.y, handLight_.z, handLightStrength_);
    glUniformMatrix4fv(uLightMvp_, 1, GL_FALSE, lightMvp.m);
    glActiveTexture(GL_TEXTURE1);
    glBindTexture(GL_TEXTURE_2D, shadows ? shadowTex_ : 0);
    glActiveTexture(GL_TEXTURE0);
    glUniformMatrix4fv(uMvp_, 1, GL_FALSE, mvp.m);
    glUniform3f(uCamPos_, eye.x, eye.y, eye.z);
    if (enhanced_) glUniform3f(uFogColor_, fogColor[0] * fogTint_[0], fogColor[1] * fogTint_[1], fogColor[2] * fogTint_[2]);
    else glUniform3f(uFogColor_, fogColor[0], fogColor[1], fogColor[2]);
    glUniform2f(uFogRange_, fogStart, fogEnd);
    glUniform1f(uTime_, shaderTime_);
    glUniform2f(uScreen_, (float)width_, (float)height_);
    glUniform1f(uBrightness_, brightness_);
    glActiveTexture(GL_TEXTURE0);
    glBindTexture(GL_TEXTURE_2D, atlas_);

    const bool openSky = dim == Dimension::Overworld && !player.headInWater && !player.headInLava && !player.headInTar;
    if (openSky && (!skySunMoon_.empty() || !skyStars_.empty())) {
        // Behind everything: no fog, no depth, full brightness.
        glUniform2f(uFogRange_, 1e5f, 2e5f);
        glUniform1f(uBrightness_, 1.0f);
        glDepthMask(GL_FALSE);
        glEnable(GL_BLEND);
        glBlendFunc(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA);
        if (starAlpha_ > 0.01f) {
            glUniform1f(uAlpha_, starAlpha_ * 0.99f);
            streamDraw(skyStars_);
        }
        glUniform1f(uAlpha_, 0.99f);
        streamDraw(skySunMoon_);
        glDisable(GL_BLEND);
        glDepthMask(GL_TRUE);
        glUniform2f(uFogRange_, fogStart, fogEnd);
        glUniform1f(uBrightness_, brightness_);
        glBindTexture(GL_TEXTURE_2D, atlas_);
    }

    std::vector<const GpuMesh*> visible;
    std::vector<float> visibleHoriz;
    visible.reserve(meshSrc_->size());
    visibleHoriz.reserve(meshSrc_->size());
    // 3.0.3 performance: a real view-frustum test (six planes out of the view-projection matrix) per chunk box.
    // The old test only dropped chunks behind the camera, so about half of the ring was still sent to the GPU.
    float fp[6][4];
    {
        const float* q = mvp.m;
        for (int r = 0; r < 4; ++r) {
            fp[0][r] = q[3 + 4 * r] + q[0 + 4 * r];  // left
            fp[1][r] = q[3 + 4 * r] - q[0 + 4 * r];  // right
            fp[2][r] = q[3 + 4 * r] + q[1 + 4 * r];  // bottom
            fp[3][r] = q[3 + 4 * r] - q[1 + 4 * r];  // top
            fp[4][r] = q[3 + 4 * r] + q[2 + 4 * r];  // near
            fp[5][r] = q[3 + 4 * r] - q[2 + 4 * r];  // far
        }
    }
    for (auto& [key, m] : *meshSrc_) {
        int cx = (int)(key >> 32), cz = (int32_t)(uint32_t)key;
        Vec3 center(cx * kChunkSize + 8.0f, eye.y, cz * kChunkSize + 8.0f);
        Vec3 rel = center - eye;
        float horiz = std::sqrt(rel.x * rel.x + rel.z * rel.z);
        if (horiz > renderDistance + 12) continue;
        if (horiz > 24) {
            // The box of the whole chunk column (one block of slack): out if it lies fully outside one plane.
            const float x0 = cx * kChunkSize - 1.0f, x1 = x0 + kChunkSize + 2.0f;
            const float z0 = cz * kChunkSize - 1.0f, z1 = z0 + kChunkSize + 2.0f;
            const float y0 = -1.0f, y1 = (float)kChunkHeight + 1.0f;
            bool outside = false;
            for (int i = 0; i < 6 && !outside; ++i) {
                const float* a = fp[i];
                const float px = a[0] >= 0 ? x1 : x0, py = a[1] >= 0 ? y1 : y0, pz = a[2] >= 0 ? z1 : z0;
                outside = a[0] * px + a[1] * py + a[2] * pz + a[3] < 0;
            }
            if (outside) continue;
        }
        visible.push_back(&m);
        visibleHoriz.push_back(horiz);
    }

    glUniform1f(uAlpha_, 1.0f);
    stats_.chunksVisible = (int)visible.size();
    for (const GpuMesh* m : visible)
        if (m->count[0]) {
            glBindVertexArray(m->vao[0]);
            glUniform3f(uPosScale_, kChunkVertexScale, kChunkVertexScale, kChunkVertexScale);
            glUniform3f(uPosOffset_, m->origin.x, m->origin.y, m->origin.z);
            glDrawElements(GL_TRIANGLES, m->count[0], GL_UNSIGNED_INT, 0);
            ++stats_.drawCalls;
            stats_.tris += m->count[0] / 3;
            stats_.verts += m->vcount[0];
            stats_.bytes += (long long)m->vcount[0] * (long long)sizeof(ChunkVertex);
        }

    glUniform3f(uPosScale_, 1, 1, 1);
    glUniform3f(uPosOffset_, 0, 0, 0);
    if (openSky && !skyClouds_.empty()) {
        // Clouds fade with distance like the terrain, never with the sky behind them.
        glUniform2f(uFogRange_, fogStart * 1.6f, fogEnd * 1.9f);
        glUniform1f(uBrightness_, 1.0f);
        glUniform1f(uAlpha_, 1.0f);
        streamDraw(skyClouds_);
        glUniform2f(uFogRange_, fogStart, fogEnd);
        glUniform1f(uBrightness_, brightness_);
    }

    glEnable(GL_BLEND);
    glBlendFunc(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA);
    glDepthMask(GL_FALSE);
    glDisable(GL_CULL_FACE);  // water surface visible from below too
    glUniform1f(uAlpha_, 0.8f);
    for (const GpuMesh* m : visible)
        if (m->count[1]) {
            glBindVertexArray(m->vao[1]);
            glUniform3f(uPosScale_, kChunkVertexScale, kChunkVertexScale, kChunkVertexScale);
            glUniform3f(uPosOffset_, m->origin.x, m->origin.y, m->origin.z);
            glDrawElements(GL_TRIANGLES, m->count[1], GL_UNSIGNED_INT, 0);
            ++stats_.drawCalls;
            stats_.tris += m->count[1] / 3;
            stats_.verts += m->vcount[1];
            stats_.bytes += (long long)m->vcount[1] * (long long)sizeof(ChunkVertex);
        }
    if (!farPass_) {
        // The portal blocks (the far side's own are never drawn in the picture: the camera stands in one).
        const float hide = hidePortalDist_;
        for (size_t i = 0; i < visible.size(); ++i) {
            const GpuMesh* m = visible[i];
            if (!m->count[2] || (hide > 0 && visibleHoriz[i] <= hide)) continue;
            glBindVertexArray(m->vao[2]);
            glUniform3f(uPosScale_, kChunkVertexScale, kChunkVertexScale, kChunkVertexScale);
            glUniform3f(uPosOffset_, m->origin.x, m->origin.y, m->origin.z);
            glDrawElements(GL_TRIANGLES, m->count[2], GL_UNSIGNED_INT, 0);
            ++stats_.drawCalls;
            stats_.tris += m->count[2] / 3;
            stats_.verts += m->vcount[2];
            stats_.bytes += (long long)m->vcount[2] * (long long)sizeof(ChunkVertex);
        }
    }
    glUniform3f(uPosScale_, 1, 1, 1);
    glUniform3f(uPosOffset_, 0, 0, 0);
    glEnable(GL_CULL_FACE);
    glDepthMask(GL_TRUE);

    if (selection.hit) {
        // Black wireframe around the targeted block.
        const float e = 0.002f;
        float x0 = selection.x - e, y0 = selection.y - e, z0 = selection.z - e;
        float x1 = selection.x + 1 + e, y1 = selection.y + 1 + e, z1 = selection.z + 1 + e;
        if (selection.sub >= 0) {
            // 4.1.0: a cell of quarter blocks frames the quarter under the crosshair, not the whole cell.
            const float qx = (selection.sub & 1) ? 0.5f : 0.0f, qz = (selection.sub & 2) ? 0.5f : 0.0f;
            const float qy = (selection.sub & 4) ? 0.5f : 0.0f;
            x0 = selection.x + qx - e, x1 = selection.x + qx + 0.5f + e;
            y0 = selection.y + qy - e, y1 = selection.y + qy + 0.5f + e;
            z0 = selection.z + qz - e, z1 = selection.z + qz + 0.5f + e;
        }
        const float c[8][3] = {{x0, y0, z0}, {x1, y0, z0}, {x1, y0, z1}, {x0, y0, z1},
                               {x0, y1, z0}, {x1, y1, z0}, {x1, y1, z1}, {x0, y1, z1}};
        const int edges[24] = {0, 1, 1, 2, 2, 3, 3, 0, 4, 5, 5, 6, 6, 7, 7, 4, 0, 4, 1, 5, 2, 6, 3, 7};
        UiVertex lines[24];
        for (int i = 0; i < 24; ++i) lines[i] = {c[edges[i]][0], c[edges[i]][1], c[edges[i]][2], 0, 0, 0, 0, 0, 0.6f};
        glUseProgram(uiProg_);
        glUniformMatrix4fv(uUiProj_, 1, GL_FALSE, mvp.m);
        glUniform1i(uUiUseTex_, 0);
        glBindVertexArray(lineVao_);
        glBindBuffer(GL_ARRAY_BUFFER, lineVbo_);
        glBufferData(GL_ARRAY_BUFFER, sizeof lines, lines, GL_STREAM_DRAW);
        glLineWidth(2.0f);
        glDrawArrays(GL_LINES, 0, 24);

        if (breakProgress > 0) {
            // Mining feedback: cracks that grow in ten stages on every face of the block (style C), and a faint darkening.
            if (!crackTex_) {
                const std::vector<uint8_t> strip = buildCrackStrip();
                uploadNearest(crackTex_, strip, 160, 16);
            }
            const int faces[6][4] = {{4, 7, 6, 5}, {0, 1, 2, 3}, {0, 4, 5, 1}, {3, 2, 6, 7}, {1, 5, 6, 2}, {0, 3, 7, 4}};
            const int stage = std::max(0, std::min(9, (int)(breakProgress * 10.0f)));
            const float u0 = stage / 10.0f, u1 = (stage + 1) / 10.0f;
            const float uv[4][2] = {{u0, 1}, {u1, 1}, {u1, 0}, {u0, 0}};
            UiVertex tris[36];
            int n = 0;
            for (auto& f : faces)
                for (int k : {0, 1, 2, 0, 2, 3})
                    tris[n++] = {c[f[k]][0], c[f[k]][1], c[f[k]][2], uv[k][0], uv[k][1], 1, 1, 1, 1};
            glEnable(GL_POLYGON_OFFSET_FILL);
            glPolygonOffset(-1, -1);
            glDisable(GL_CULL_FACE);
            glUniform1i(uUiUseTex_, 0);
            UiVertex dim6[36];
            for (int i = 0; i < 36; ++i) dim6[i] = {tris[i].x, tris[i].y, tris[i].z, 0, 0, 0, 0, 0, 0.08f + 0.30f * breakProgress};
            glBufferData(GL_ARRAY_BUFFER, sizeof dim6, dim6, GL_STREAM_DRAW);
            glDrawArrays(GL_TRIANGLES, 0, 36);
            glUniform1i(uUiUseTex_, 1);
            glActiveTexture(GL_TEXTURE0);
            glBindTexture(GL_TEXTURE_2D, crackTex_);
            glBufferData(GL_ARRAY_BUFFER, sizeof tris, tris, GL_STREAM_DRAW);
            glDrawArrays(GL_TRIANGLES, 0, 36);
            glEnable(GL_CULL_FACE);
            glDisable(GL_POLYGON_OFFSET_FILL);
        }
    }
    glDisable(GL_BLEND);
    glBindVertexArray(0);
}

// ---- Portal view (test) ----
bool Renderer::portalViewInit() {
    const int w = std::max(64, width_ / pvDiv_), h = std::max(64, height_ / pvDiv_);
    if (pvOk_ && pvW_ == w && pvH_ == h) return true;
    if (pvTried_ && !pvOk_ && pvW_ == w && pvH_ == h) return false;
    pvTried_ = true;
    pvOk_ = false;
    pvW_ = w, pvH_ = h;
    if (pvFbo_) glDeleteFramebuffers(1, &pvFbo_);
    if (pvTex_) glDeleteTextures(1, &pvTex_);
    if (pvDepth_) glDeleteRenderbuffers(1, &pvDepth_);
    pvFbo_ = pvTex_ = pvDepth_ = 0;
    glGenTextures(1, &pvTex_);
    glBindTexture(GL_TEXTURE_2D, pvTex_);
    glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA, w, h, 0, GL_RGBA, GL_UNSIGNED_BYTE, nullptr);
    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_LINEAR);
    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_LINEAR);
    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
    glGenRenderbuffers(1, &pvDepth_);
    glBindRenderbuffer(GL_RENDERBUFFER, pvDepth_);
    glRenderbufferStorage(GL_RENDERBUFFER, GL_DEPTH_COMPONENT16, w, h);
    glGenFramebuffers(1, &pvFbo_);
    glBindFramebuffer(GL_FRAMEBUFFER, pvFbo_);
    glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, pvTex_, 0);
    glFramebufferRenderbuffer(GL_FRAMEBUFFER, GL_DEPTH_ATTACHMENT, GL_RENDERBUFFER, pvDepth_);
    const bool complete = glCheckFramebufferStatus(GL_FRAMEBUFFER) == GL_FRAMEBUFFER_COMPLETE;
    glBindFramebuffer(GL_FRAMEBUFFER, 0);
    glBindTexture(GL_TEXTURE_2D, 0);
    if (!complete) {
        LOGE("portal view: framebuffer incomplete");
        return false;
    }
    if (!pvProg_) {
        static const char* vs = R"(#version 300 es
layout(location = 0) in vec3 aPos;
uniform mat4 uMvp;
void main() { gl_Position = uMvp * vec4(aPos, 1.0); }
)";
        static const char* fs = R"(#version 300 es
precision mediump float;
uniform sampler2D uTex;
uniform vec2 uScreen;
out vec4 oColor;
void main() { oColor = vec4(texture(uTex, gl_FragCoord.xy / uScreen).rgb, 1.0); }
)";
        pvProg_ = link(vs, fs);
        if (!pvProg_) return false;
        pvMvp_ = glGetUniformLocation(pvProg_, "uMvp");
        pvScreen_ = glGetUniformLocation(pvProg_, "uScreen");
        pvTexU_ = glGetUniformLocation(pvProg_, "uTex");
        glGenVertexArrays(1, &pvVao_);
        glGenBuffers(1, &pvVbo_);
        glBindVertexArray(pvVao_);
        glBindBuffer(GL_ARRAY_BUFFER, pvVbo_);
        glEnableVertexAttribArray(0);
        glVertexAttribPointer(0, 3, GL_FLOAT, GL_FALSE, 3 * sizeof(float), nullptr);
        glBindVertexArray(0);
    }
    pvOk_ = true;
    return true;
}

void Renderer::uploadFarMesh(int cx, int cz, const ChunkMesh& mesh) {
    farDirty_ = true;
    GpuMesh& m = meshes2_[((int64_t)cx << 32) | (uint32_t)cz];
    uploadPart(m, 0, mesh.opaque, cx, cz);
    uploadPart(m, 1, mesh.translucent, cx, cz);
    uploadPart(m, 2, mesh.portal, cx, cz);
    glBindVertexArray(0);
}

void Renderer::dropFarMesh(int cx, int cz) {
    auto it = meshes2_.find(((int64_t)cx << 32) | (uint32_t)cz);
    if (it == meshes2_.end()) return;
    farDirty_ = true;
    freeMesh(it->second);
    meshes2_.erase(it);
}

void Renderer::clearFarMeshes() {
    for (auto& [k, m] : meshes2_) freeMesh(m);
    meshes2_.clear();
    farDirty_ = true;
}

void Renderer::drawFarView(const Player& camera, Dimension dim, float renderDistance, float fovDegrees, const std::vector<Vertex>* extraVerts) {
    if (!portalViewInit()) return;
    glBindFramebuffer(GL_FRAMEBUFFER, pvFbo_);
    glViewport(0, 0, pvW_, pvH_);
    farPass_ = true;
    meshSrc_ = &meshes2_;
    drawWorld(camera, dim, RayHit{}, 0, renderDistance, fovDegrees);
    if (extraVerts && !extraVerts->empty()) drawParticles(*extraVerts);  // 3.0.3: far mobs and items, still in the far frame
    farPass_ = false;
    meshSrc_ = &meshes_;
    glBindFramebuffer(GL_FRAMEBUFFER, 0);
    glViewport(0, 0, width_, height_);
    farDirty_ = false;
}

void Renderer::drawPortalQuads(const std::vector<float>& xyz) {
    if (!pvOk_ || !pvProg_ || xyz.size() < 9) return;
    glUseProgram(pvProg_);
    glUniformMatrix4fv(pvMvp_, 1, GL_FALSE, lastMvp_.m);
    glUniform2f(pvScreen_, (float)width_, (float)height_);
    glActiveTexture(GL_TEXTURE0);
    glBindTexture(GL_TEXTURE_2D, pvTex_);
    glUniform1i(pvTexU_, 0);
    glDisable(GL_CULL_FACE);
    glEnable(GL_POLYGON_OFFSET_FILL);
    glPolygonOffset(-1, -1);
    glBindVertexArray(pvVao_);
    glBindBuffer(GL_ARRAY_BUFFER, pvVbo_);
    glBufferData(GL_ARRAY_BUFFER, xyz.size() * sizeof(float), xyz.data(), GL_STREAM_DRAW);
    glDrawArrays(GL_TRIANGLES, 0, (GLsizei)(xyz.size() / 3));
    glBindVertexArray(0);
    glDisable(GL_POLYGON_OFFSET_FILL);
    glEnable(GL_CULL_FACE);
    glBindTexture(GL_TEXTURE_2D, atlas_);
}

void Renderer::setFogColors(const float sky[3], const float nether[3]) {
    for (int i = 0; i < 3; ++i) {
        sky_[i] = sky[i];
        netherFog_[i] = nether[i];
    }
}

void Renderer::drawUi(const UiList& list, float guiWidth, float guiHeight) {
    if (list.verts.empty()) return;
    std::vector<UiVertex> verts;
    verts.reserve(list.verts.size());
    for (const UiVert& v : list.verts) verts.push_back({v.x, v.y, 0, v.u, v.v, v.r, v.g, v.b, v.a});

    glDisable(GL_DEPTH_TEST);
    glDisable(GL_CULL_FACE);
    glEnable(GL_BLEND);
    glBlendFunc(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA);
    glUseProgram(uiProg_);
    // GUI pixels with the origin in the top-left corner.
    Mat4 proj = Mat4::ortho(0, guiWidth, guiHeight, 0);
    glUniformMatrix4fv(uUiProj_, 1, GL_FALSE, proj.m);
    glBindVertexArray(uiVao_);
    glBindBuffer(GL_ARRAY_BUFFER, uiVbo_);
    glBufferData(GL_ARRAY_BUFFER, verts.size() * sizeof(UiVertex), verts.data(), GL_STREAM_DRAW);
    glActiveTexture(GL_TEXTURE0);
    int first = 0;
    for (auto [tex, count] : list.runs) {
        glUniform1i(uUiUseTex_, tex != TexNone);
        if (tex != TexNone) glBindTexture(GL_TEXTURE_2D, tex == TexAtlas ? atlas_ : tex == TexSkins ? skinAtlas_ : tex == TexMap ? map_ : tex == TexLogo ? logo_ : gui_);
        glDrawArrays(GL_TRIANGLES, first, count);
        first += count;
    }
    glBindVertexArray(0);
    glDisable(GL_BLEND);
    glEnable(GL_CULL_FACE);
    glEnable(GL_DEPTH_TEST);
}

}  // namespace vc
