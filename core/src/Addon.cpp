#include "vcs/Addon.h"

namespace vcs {

const Asset* Addon::asset(const std::string& path) const {
    for (const Asset& a : assets)
        if (a.path == path) return &a;
    return nullptr;
}

void Addon::putAsset(const std::string& path, std::vector<uint8_t> data) {
    for (Asset& a : assets)
        if (a.path == path) {
            a.data = std::move(data);
            return;
        }
    assets.push_back({path, std::move(data)});
}

bool Addon::ownsKey(const std::string& key) const {
    const std::string prefix = ns + ":";
    if (key.compare(0, prefix.size(), prefix) != 0) return false;
    const std::string id = key.substr(prefix.size());
    for (const Block& b : blocks)
        if (b.id == id) return true;
    for (const Item& i : items)
        if (i.id == id) return true;
    return false;
}

}  // namespace vcs
