#pragma once
#include <string>
#include <vector>

#include "vcs/Serialize.h"

namespace vcs {

// A .vcaddon is a plain zip of the add-on's files.
// writeZip compresses with deflate (zlib); readZip reads stored and deflated entries.
std::vector<uint8_t> writeZip(const FileMap& files);
bool readZip(const std::vector<uint8_t>& zip, FileMap& out, std::string& error);

}  // namespace vcs
