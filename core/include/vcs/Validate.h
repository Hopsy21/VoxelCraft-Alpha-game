#pragma once
#include <string>
#include <vector>

#include "vcs/Addon.h"

namespace vcs {

struct Issue {
    enum class Level { Error, Warning };
    Level level = Level::Error;
    std::string where;    // "blocks[2] ruby_bricks", "recipes[0]", "manifest"
    std::string message;  // English, one short sentence
};

// Checks an add-on the way the game will read it. Errors stop a build; warnings don't.
std::vector<Issue> validate(const Addon& addon);

bool hasErrors(const std::vector<Issue>& issues);
std::string format(const Issue& issue);  // "error: blocks[2] ruby_bricks: texture ... is missing"

// a-z, 0-9 and _ only, 1..48 characters.
bool validId(const std::string& id);

}  // namespace vcs
