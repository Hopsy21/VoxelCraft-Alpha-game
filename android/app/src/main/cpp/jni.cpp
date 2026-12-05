// The bridge between the Android screens (Java) and the studio engine (core/).
// The Java side edits the project folder's JSON and PNG files; the engine creates,
// checks and builds them.
#include <jni.h>

#include <string>

#include "vcs/Project.h"
#include "vcs/Validate.h"

using namespace vcs;

namespace {
std::string str(JNIEnv* env, jstring s) {
    const char* c = env->GetStringUTFChars(s, nullptr);
    std::string out(c);
    env->ReleaseStringUTFChars(s, c);
    return out;
}
jstring jstr(JNIEnv* env, const std::string& s) { return env->NewStringUTF(s.c_str()); }
}  // namespace

extern "C" {

// Returns "" or an error.
JNIEXPORT jstring JNICALL Java_cz_voxelsoftworks_vcstudio_Core_create(JNIEnv* env, jclass, jstring dir, jstring ns, jstring name) {
    std::string err;
    if (!validId(str(env, ns))) return jstr(env, "The namespace may only use a-z, 0-9 and _");
    if (!saveProject(str(env, dir), starterAddon(str(env, ns), str(env, name)), err)) return jstr(env, err);
    return jstr(env, "");
}

// One line per problem: "E <where>: <message>" or "W <where>: <message>". Empty = no problems.
JNIEXPORT jstring JNICALL Java_cz_voxelsoftworks_vcstudio_Core_check(JNIEnv* env, jclass, jstring dir) {
    Addon a;
    std::string err;
    if (!loadProject(str(env, dir), a, err)) return jstr(env, "E project: " + err + "\n");
    std::string out;
    for (const Issue& i : validate(a))
        out += std::string(i.level == Issue::Level::Error ? "E " : "W ") + i.where + ": " + i.message + "\n";
    return jstr(env, out);
}

// Validates and writes the .vcaddon. Returns "" or an error.
JNIEXPORT jstring JNICALL Java_cz_voxelsoftworks_vcstudio_Core_build(JNIEnv* env, jclass, jstring dir, jstring file) {
    Addon a;
    std::string err;
    if (!loadProject(str(env, dir), a, err)) return jstr(env, err);
    if (hasErrors(validate(a))) return jstr(env, "Fix the errors first (Check).");
    if (!buildVcaddon(a, str(env, file), err)) return jstr(env, err);
    return jstr(env, "");
}

}  // extern "C"
