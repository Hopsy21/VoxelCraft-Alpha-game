#include "vcs/Png.h"

#include <zlib.h>

#include <cstring>
#include <string>

namespace vcs {
namespace {

void put32be(std::vector<uint8_t>& o, uint32_t v) {
    o.push_back(v >> 24), o.push_back((v >> 16) & 0xff), o.push_back((v >> 8) & 0xff), o.push_back(v & 0xff);
}

void chunk(std::vector<uint8_t>& o, const char* type, const std::vector<uint8_t>& data) {
    put32be(o, (uint32_t)data.size());
    const size_t start = o.size();
    o.insert(o.end(), type, type + 4);
    o.insert(o.end(), data.begin(), data.end());
    put32be(o, (uint32_t)crc32(0, &o[start], (uInt)(o.size() - start)));
}

}  // namespace

std::vector<uint8_t> encodePng(const Image& img) {
    std::vector<uint8_t> out = {0x89, 'P', 'N', 'G', 0x0d, 0x0a, 0x1a, 0x0a};
    std::vector<uint8_t> ihdr;
    put32be(ihdr, (uint32_t)img.w), put32be(ihdr, (uint32_t)img.h);
    ihdr.insert(ihdr.end(), {8, 6, 0, 0, 0});  // 8-bit RGBA
    chunk(out, "IHDR", ihdr);
    std::vector<uint8_t> raw;
    raw.reserve((size_t)img.h * (img.w * 4 + 1));
    for (int y = 0; y < img.h; ++y) {
        raw.push_back(0);  // no filter
        const uint8_t* row = &img.rgba[(size_t)y * img.w * 4];
        raw.insert(raw.end(), row, row + img.w * 4);
    }
    uLongf size = compressBound((uLong)raw.size());
    std::vector<uint8_t> z(size);
    compress2(z.data(), &size, raw.data(), (uLong)raw.size(), 9);
    z.resize(size);
    chunk(out, "IDAT", z);
    chunk(out, "IEND", {});
    return out;
}

bool pngSize(const std::vector<uint8_t>& png, int& w, int& h) {
    static const uint8_t sig[8] = {0x89, 'P', 'N', 'G', 0x0d, 0x0a, 0x1a, 0x0a};
    if (png.size() < 24 || std::memcmp(png.data(), sig, 8) != 0 || std::memcmp(&png[12], "IHDR", 4) != 0) return false;
    auto be = [&](size_t i) { return (int)((png[i] << 24) | (png[i + 1] << 16) | (png[i + 2] << 8) | png[i + 3]); };
    w = be(16), h = be(20);
    return true;
}

}  // namespace vcs
