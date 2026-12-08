#include "AsyncMesh.h"

namespace vc {

AsyncMesher::AsyncMesher() {
    try {
        thread_ = std::thread([this] { run(); });
        ok_ = true;
    } catch (...) {
        ok_ = false;  // no thread: everything stays on the game thread
    }
}

AsyncMesher::~AsyncMesher() {
    {
        std::lock_guard<std::mutex> lk(mu_);
        stop_ = true;
    }
    cv_.notify_all();
    if (thread_.joinable()) thread_.join();
}

bool AsyncMesher::submit(const World& world, const Chunk& chunk, bool solidLeaves) {
    if (!ok_) return false;
    if (world.flowLevels && world.flowLevels->size() > 4096) return false;  // a lot of moving liquid: keep it simple
    const int cx = chunk.cx, cz = chunk.cz;
    Job job;
    job.chunks.reserve(9);
    for (int dx = -1; dx <= 1; ++dx)
        for (int dz = -1; dz <= 1; ++dz) {
            const Chunk* c = world.getChunk(cx + dx, cz + dz);
            if (!c) {
                if (!dx || !dz) return false;  // a side neighbour is missing: not meshable yet
                continue;
            }
            prepareChunkLights(*c);  // so the copy carries the glowing-block list
            job.chunks.push_back(std::make_unique<Chunk>(*c));
        }
    if (&world != lastWorld_ || !config_) {
        lastWorld_ = &world;
        config_ = std::make_shared<const GenConfig>(world.config());
        ++epoch_;
    }
    job.key = (int64_t)(((uint64_t)(uint32_t)cx << 32) | (uint32_t)cz);
    job.uid = chunk.uid;
    job.rev = chunk.dirty.rev;
    job.cx = cx, job.cz = cz;
    job.gen = gen_.load();
    job.epoch = epoch_;
    job.solidLeaves = solidLeaves;
    job.config = config_;
    job.seed = world.seed();
    job.dim = world.dimension();
    if (world.flowLevels) job.flow = *world.flowLevels;
    job.openChests = world.openChests;
    {
        std::lock_guard<std::mutex> lk(mu_);
        jobs_.push_back(std::move(job));
        ++inflight_;
    }
    cv_.notify_one();
    return true;
}

bool AsyncMesher::poll(Result& out) {
    std::lock_guard<std::mutex> lk(mu_);
    while (!results_.empty()) {
        Result r = std::move(results_.front());
        results_.pop_front();
        if (r.gen != gen_.load()) continue;  // from before a cancelAll
        out = std::move(r);
        return true;
    }
    return false;
}

void AsyncMesher::cancelAll() {
    std::unique_lock<std::mutex> lk(mu_);
    gen_.fetch_add(1);
    inflight_ -= (int)jobs_.size();
    jobs_.clear();
    results_.clear();
    idleCv_.wait_until(lk, std::chrono::system_clock::now() + std::chrono::seconds(2), [this] { return !busy_; });
    if (busy_) ok_ = false;  // the worker hangs: give up on it, the game thread takes over
    results_.clear();
    lastWorld_ = nullptr;
}

void AsyncMesher::run() {
    std::unique_ptr<World> mesh;
    uint64_t meshEpoch = 0;
    for (;;) {
        Job job;
        {
            std::unique_lock<std::mutex> lk(mu_);
            cv_.wait(lk, [this] { return stop_ || !jobs_.empty(); });
            if (stop_) return;
            job = std::move(jobs_.front());
            jobs_.pop_front();
            busy_ = true;
        }
        Result res;
        bool good = false;
        try {
            if (!mesh || meshEpoch != job.epoch) {
                mesh = std::make_unique<World>(job.seed, job.dim, *job.config);
                meshEpoch = job.epoch;
            }
            mesh->flowLevels = &job.flow;
            mesh->openChests = job.openChests;
            Chunk* mid = nullptr;
            for (auto& c : job.chunks)
                if (c->cx == job.cx && c->cz == job.cz) mid = c.get();
            mesh->replaceChunks(std::move(job.chunks));
            if (mid) {
                g_meshSolidLeaves = job.solidLeaves;
                g_meshSkipPortals = false;
                buildChunkMesh(*mesh, *mid, res.mesh);
                good = true;
            }
            mesh->flowLevels = nullptr;
        } catch (...) {
            ok_ = false;  // from now on the game thread builds the meshes itself
            mesh.reset();
        }
        {
            std::lock_guard<std::mutex> lk(mu_);
            if (good) {
                res.key = job.key;
                res.chunkUid = job.uid;
                res.gen = job.gen;
                res.rev = job.rev;
                results_.push_back(std::move(res));
            }
            --inflight_;
            busy_ = false;
        }
        idleCv_.notify_all();
    }
}

}  // namespace vc
