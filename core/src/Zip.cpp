#include "vcs/Zip.h"

#include <zlib.h>

#include <cstring>

namespace vcs {
namespace {

void put16(std::vector<uint8_t>& o, uint32_t v) { o.push_back(v & 0xff), o.push_back((v >> 8) & 0xff); }
void put32(std::vector<uint8_t>& o, uint32_t v) { put16(o, v & 0xffff), put16(o, v >> 16); }
uint32_t get16(const uint8_t* p) { return p[0] | (p[1] << 8); }
uint32_t get32(const uint8_t* p) { return get16(p) | (get16(p + 2) << 16); }

bool deflateRaw(const std::vector<uint8_t>& in, std::vector<uint8_t>& out) {
    z_stream z{};
    if (deflateInit2(&z, 9, Z_DEFLATED, -15, 8, Z_DEFAULT_STRATEGY) != Z_OK) return false;
    out.resize(deflateBound(&z, (uLong)in.size()) + 16);
    z.next_in = const_cast<Bytef*>(in.data());
    z.avail_in = (uInt)in.size();
    z.next_out = out.data();
    z.avail_out = (uInt)out.size();
    const int r = deflate(&z, Z_FINISH);
    out.resize(z.total_out);
    deflateEnd(&z);
    return r == Z_STREAM_END;
}

bool inflateRaw(const uint8_t* in, size_t n, size_t outSize, std::vector<uint8_t>& out) {
    z_stream z{};
    if (inflateInit2(&z, -15) != Z_OK) return false;
    out.resize(outSize);
    z.next_in = const_cast<Bytef*>(in);
    z.avail_in = (uInt)n;
    z.next_out = out.data();
    z.avail_out = (uInt)out.size();
    const int r = inflate(&z, Z_FINISH);
    inflateEnd(&z);
    return r == Z_STREAM_END && z.total_out == outSize;
}

}  // namespace

std::vector<uint8_t> writeZip(const FileMap& files) {
    std::vector<uint8_t> out, central;
    uint16_t count = 0;
    for (const auto& [path, data] : files) {
        const uint32_t crc = (uint32_t)crc32(0, data.data(), (uInt)data.size());
        std::vector<uint8_t> packed;
        uint16_t method = 8;
        if (!deflateRaw(data, packed) || packed.size() >= data.size()) packed = data, method = 0;
        const uint32_t offset = (uint32_t)out.size();
        // Local file header.
        put32(out, 0x04034b50), put16(out, 20), put16(out, 0x0800), put16(out, method);
        put16(out, 0), put16(out, 0x21);  // time 00:00, date 1980-01-01
        put32(out, crc), put32(out, (uint32_t)packed.size()), put32(out, (uint32_t)data.size());
        put16(out, (uint16_t)path.size()), put16(out, 0);
        out.insert(out.end(), path.begin(), path.end());
        out.insert(out.end(), packed.begin(), packed.end());
        // Central directory entry.
        put32(central, 0x02014b50), put16(central, 20), put16(central, 20), put16(central, 0x0800), put16(central, method);
        put16(central, 0), put16(central, 0x21);
        put32(central, crc), put32(central, (uint32_t)packed.size()), put32(central, (uint32_t)data.size());
        put16(central, (uint16_t)path.size()), put16(central, 0), put16(central, 0), put16(central, 0), put16(central, 0);
        put32(central, 0), put32(central, offset);
        central.insert(central.end(), path.begin(), path.end());
        ++count;
    }
    const uint32_t cdOffset = (uint32_t)out.size();
    out.insert(out.end(), central.begin(), central.end());
    put32(out, 0x06054b50), put16(out, 0), put16(out, 0), put16(out, count), put16(out, count);
    put32(out, (uint32_t)central.size()), put32(out, cdOffset), put16(out, 0);
    return out;
}

bool readZip(const std::vector<uint8_t>& zip, FileMap& out, std::string& error) {
    out.clear();
    const size_t n = zip.size();
    if (n < 22) return error = "not a zip file (too small)", false;
    size_t eocd = std::string::npos;
    for (size_t i = n - 22 + 1; i-- > 0 && n - i <= 22 + 65535;)
        if (get32(&zip[i]) == 0x06054b50) {
            eocd = i;
            break;
        }
    if (eocd == std::string::npos) return error = "not a zip file (no end record)", false;
    const uint32_t entries = get16(&zip[eocd + 10]);
    size_t p = get32(&zip[eocd + 16]);
    for (uint32_t e = 0; e < entries; ++e) {
        if (p + 46 > n || get32(&zip[p]) != 0x02014b50) return error = "broken zip directory", false;
        const uint32_t method = get16(&zip[p + 10]), csize = get32(&zip[p + 20]), usize = get32(&zip[p + 24]);
        const uint32_t nameLen = get16(&zip[p + 28]), extraLen = get16(&zip[p + 30]), commentLen = get16(&zip[p + 32]);
        const uint32_t local = get32(&zip[p + 42]);
        if (p + 46 + nameLen > n) return error = "broken zip directory", false;
        std::string name(reinterpret_cast<const char*>(&zip[p + 46]), nameLen);
        p += 46 + nameLen + extraLen + commentLen;
        if (name.empty() || name.back() == '/') continue;  // folder entry
        if (name.find("..") != std::string::npos || name[0] == '/') return error = "unsafe path in zip: " + name, false;
        if (local + 30 > n || get32(&zip[local]) != 0x04034b50) return error = "broken zip entry: " + name, false;
        const size_t data = local + 30 + get16(&zip[local + 26]) + get16(&zip[local + 28]);
        if (data + csize > n) return error = "broken zip entry: " + name, false;
        std::vector<uint8_t> bytes;
        if (method == 0) bytes.assign(zip.begin() + data, zip.begin() + data + csize);
        else if (method == 8) {
            if (!inflateRaw(&zip[data], csize, usize, bytes)) return error = "cannot unpack " + name, false;
        } else return error = "unsupported compression in " + name, false;
        out[name] = std::move(bytes);
    }
    return true;
}

}  // namespace vcs
