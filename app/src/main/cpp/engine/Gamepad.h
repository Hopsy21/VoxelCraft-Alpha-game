#pragma once

namespace vc {

// Physical gamepad support, D-pad design:
//   D-pad / left stick  move          right stick  look
//   A jump              B sneak       X mine       Y place/use
//   LB/RB hotbar        Start pause   Back inventory
// Button ids are our own; main.cpp maps Android AKEYCODE_BUTTON_* and
// AKEYCODE_DPAD_* onto them, so the engine stays platform free.
enum GamepadButton {
    PadA = 0,
    PadB,
    PadX,
    PadY,
    PadLB,
    PadRB,
    PadStart,
    PadBack,
    PadDpadUp,
    PadDpadDown,
    PadDpadLeft,
    PadDpadRight,
};

}  // namespace vc
