cmake_minimum_required(VERSION 3.16)
project(VCAddonStudio CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

find_package(ZLIB REQUIRED)

# The studio engine: data model, JSON, validation, zip and png. No UI, no platform code,
# so the same library runs in the Android app, the command line and the tests.
add_library(vcstudio_core STATIC
    core/src/Addon.cpp
    core/src/Json.cpp
    core/src/Png.cpp
    core/src/Project.cpp
    core/src/Serialize.cpp
    core/src/Validate.cpp
    core/src/Zip.cpp)
target_include_directories(vcstudio_core PUBLIC core/include)
target_link_libraries(vcstudio_core PUBLIC ZLIB::ZLIB)

if(NOT ANDROID)
    add_executable(vcstudio cli/vcstudio.cpp)
    target_link_libraries(vcstudio PRIVATE vcstudio_core)

    enable_testing()
    add_executable(vcstudio_tests tests/core_tests.cpp)
    target_link_libraries(vcstudio_tests PRIVATE vcstudio_core)
    add_test(NAME core COMMAND vcstudio_tests)
endif()
