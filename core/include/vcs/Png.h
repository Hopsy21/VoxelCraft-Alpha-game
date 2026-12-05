#pragma once
#include <cstdint>
#include <vector>

namespace vcs {

// An RGBA picture, 4 bytes per pixel, rows top to bottom.
struct Image {
    int w = 0, h = 0;
    std::vector<uint8_t> rgba;
    void resize(int width, int height) { w = width, h = height, rgba.assign((size_t)w * h * 4, 0); }
    uint8_t* at(int x, int y) { return &rgba[((size_t)y * w + x) * 4]; }
};

std::vector<uint8_t> encodePng(const Image& img);
// Reads only the PNG header: true and the size if the bytes are a PNG.
bool pngSize(const std::vector<uint8_t>& png, int& w, int& h);

}  // namespace vcs
