#pragma once
#include <cstdint>
#include <functional>
#include <vector>

#include "Math.h"
#include "Mesher.h"

namespace vc {

// 3D models of flat items (tools, ingots, flowers): the 16x16 sprite is extruded
// one pixel deep, with side walls along every edge of the opaque pixels, like
// held items in the classic games. Built from the atlas the game really uses, so
// texture packs change the shape too.
void setItemModelAtlas(const std::vector<uint8_t>& rgba, int size);

// Appends the model of atlas `tile`, 1 unit wide (x and y in -0.5..0.5, depth
// `depth` centred on z = 0), each corner passed through `map`.
void appendItemModel(int tile, float light, float depth, const std::function<Vec3(const Vec3&)>& map,
                     std::vector<Vertex>& out);

// Low-poly 3D tools held in the hand (the user's axe, CC0 pickaxe/shovel/hoe/sword models, converted
// into code). The handle uses `handleTile`, the head or blade `headTile` (a tile of the tool's material).
// Same placement as appendItemModel: the handle's lower end at the origin, the handle running up and right,
// length about 1.05, each corner passed through `map`.
enum class Tool3D { Axe, Pickaxe, Shovel, Hoe, Sword, Bow, Flint, Lighter, VoidLighter };
// 3.5.0: the low-poly lighters. lighterIgnite() starts the strike animation (flame burst, void shards fly out);
// fillLighterPalette writes their colours into T_LIGHTER_PALETTE of an atlas (any resolution).
void lighterIgnite();
void setLighterClock(double seconds);  // tests and the film camera: drive the animation by game time (< 0: real time)
void fillLighterPalette(std::vector<uint8_t>& rgba, int atlasSize);
void setToolHoldAngle(float rad, float roll = -100.0f);
void setToolGrip(float x, float z);  // third person: this model point (x across, z along the handle) sits in the fist (0, 0 = the handle end)  // third person: handle tilt above the forward axis (0 = first-person pose)
void setBowArrow(bool on);  // show an arrow nocked on the string while the bow is drawn
void setBowDraw(float d);  // how far the bow string is pulled (0..1) for the next bow model
void appendToolModel(Tool3D which, int headTile, int handleTile, float light, const std::function<Vec3(const Vec3&)>& map,
                     std::vector<Vertex>& out);

}  // namespace vc
