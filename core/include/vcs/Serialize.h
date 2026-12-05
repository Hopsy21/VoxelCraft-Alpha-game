#pragma once
#include <map>
#include <string>
#include <vector>

#include "vcs/Addon.h"

namespace vcs {

// The files of an add-on: path inside the add-on -> bytes.
using FileMap = std::map<std::string, std::vector<uint8_t>>;

// Addon -> files (manifest.json, content.json, recipes/<ns>.json and every asset).
FileMap toFiles(const Addon& addon);

// Files -> Addon. Unknown files are kept as assets. Returns false and fills `error`
// ("content.json: line 3, column 7: ...") when a JSON file is broken.
bool fromFiles(const FileMap& files, Addon& out, std::string& error);

}  // namespace vcs
