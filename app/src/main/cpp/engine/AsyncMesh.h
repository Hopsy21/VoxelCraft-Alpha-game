#pragma once
// 3.0.3: builds chunk meshes on a background thread so the game thread never stalls on a 10-50 ms mesh.
//
// The idea (the same one the open-source Luanti/Minetest client uses for its mesh update queue, written fresh here):
// the game thread copies the chunk and its eight neighbours ("snapshot"), the worker meshes the copies in a private
// World that only it touches, and the finished vertex lists come back through a queue. Nothing the worker reads is
// ever written by the game thread, so there is no shared mutable state apart from the two queues (one mutex).
// If anything goes wrong (no thread, an exception, a job that hangs) `available()` turns false for good and the
// renderer builds meshes on the game thread exactly as before.
#include <atomic>
#include <condition_variable>
#include <deque>
#include <memory>
#include <mutex>
#include <set>
#include <thread>
#include <unordered_map>
#include <vector>

#include "Mesher.h"
#include "World.h"

namespace vc {

class AsyncMesher {
public:
    struct Result {
        int64_t key = 0;
        uint64_t chunkUid = 0;  // Chunk::uid of the chunk it was built from
        uint64_t gen = 0;
        uint32_t rev = 0;  // the chunk's dirty.rev when the snapshot was taken
        ChunkMesh mesh;
    };

    AsyncMesher();
    ~AsyncMesher();
    AsyncMesher(const AsyncMesher&) = delete;
    AsyncMesher& operator=(const AsyncMesher&) = delete;

    bool available() const { return ok_.load(); }
    int inflight() const { return inflight_.load(); }
    uint64_t gen() const { return gen_.load(); }

    // Game thread. Copies the 3x3 chunks around `chunk` and queues the job. False: not queued (not available,
    // neighbours missing, too much liquid state to copy); the caller then builds that mesh itself.
    bool submit(const World& world, const Chunk& chunk, bool solidLeaves);
    // Game thread. Takes one finished mesh whose generation is still current; false when none is ready.
    bool poll(Result& out);
    // Game thread. Drops every queued and finished job, waits for the one being built, starts a new generation.
    void cancelAll();

private:
    struct Job {
        int64_t key;
        uint64_t uid;
        uint32_t rev;
        int cx, cz;
        uint64_t gen, epoch;
        bool solidLeaves;
        std::shared_ptr<const GenConfig> config;
        uint32_t seed;
        Dimension dim;
        std::vector<std::unique_ptr<Chunk>> chunks;
        std::unordered_map<uint64_t, uint8_t> flow;
        std::set<std::array<int, 3>> openChests;
    };
    void run();

    std::thread thread_;
    std::mutex mu_;
    std::condition_variable cv_, idleCv_;
    std::deque<Job> jobs_;
    std::deque<Result> results_;
    bool stop_ = false, busy_ = false;
    std::atomic<bool> ok_{false};
    std::atomic<int> inflight_{0};
    std::atomic<uint64_t> gen_{1};
    // Game-thread side: which world the config copy belongs to.
    const World* lastWorld_ = nullptr;
    uint64_t epoch_ = 1;
    std::shared_ptr<const GenConfig> config_;
};

}  // namespace vc
