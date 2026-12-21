#pragma once

namespace vc {

// Physical gamepad support. The buttons are the controller's own (as Android names them); what each
// one does is the player's choice (Settings > Controller), see PadAction and defaultPadAction.
// main.cpp maps Android AKEYCODE_BUTTON_* and AKEYCODE_DPAD_* onto these ids, so the engine stays
// platform free. Sticks: the left one moves, the right one looks.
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
    PadLT,  // triggers and stick presses (4.0)
    PadRT,
    PadL3,
    PadR3,
    kPadButtons
};

// What a button does.
enum PadAction {
    ActNone = 0,
    ActJump,
    ActSneak,
    ActMine,
    ActPlace,
    ActPrevSlot,
    ActNextSlot,
    ActPause,
    ActInventory,
    ActForward,
    ActBackward,
    ActLeft,
    ActRight,
    ActChat,
    kPadActions
};

inline const char* padButtonName(int b) {
    static const char* k[kPadButtons] = {"A", "B", "X", "Y", "LB", "RB", "Start", "Back / Select", "D-pad ↑", "D-pad ↓",
                                         "D-pad ←", "D-pad →", "LT", "RT", "L3 (levá páčka)", "R3 (pravá páčka)"};
    return b >= 0 && b < kPadButtons ? k[b] : "?";
}
inline const char* padActionName(int a) {  // Czech, for tr()
    static const char* k[kPadActions] = {"Nic", "Skok", "Plížení", "Kopat", "Stavět / použít", "Předchozí slot", "Další slot",
                                         "Pauza", "Inventář", "Dopředu", "Dozadu", "Doleva", "Doprava", "Chat"};
    return a >= 0 && a < kPadActions ? k[a] : "?";
}
inline int defaultPadAction(int b) {
    static const int k[kPadButtons] = {ActJump, ActSneak, ActInventory, ActPlace, ActPrevSlot, ActNextSlot, ActPause, ActChat,
                                       ActForward, ActBackward, ActLeft, ActRight, ActPlace, ActMine, ActSneak, ActNone};
    return b >= 0 && b < kPadButtons ? k[b] : ActNone;
}

}  // namespace vc
