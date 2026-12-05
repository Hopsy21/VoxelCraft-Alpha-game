#pragma once
#include <string>

#include "vcs/Addon.h"
#include "vcs/Serialize.h"

namespace vcs {

// A studio project is a plain folder with the same layout as the .vcaddon, so it can be
// edited by hand, kept in git, and built into a .vcaddon at any time.
bool loadFolder(const std::string& dir, FileMap& out, std::string& error);
bool saveFolder(const std::string& dir, const FileMap& files, std::string& error);

bool loadProject(const std::string& path, Addon& out, std::string& error);  // a folder or a .vcaddon / .zip
bool saveProject(const std::string& dir, const Addon& addon, std::string& error);
bool buildVcaddon(const Addon& addon, const std::string& file, std::string& error);

// A new add-on with one block, one item and one recipe, ready to edit.
Addon starterAddon(const std::string& ns, const std::string& name);

}  // namespace vcs
