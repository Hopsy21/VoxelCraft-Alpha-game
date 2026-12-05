cmake_minimum_required(VERSION 3.22.1)
project(vcstudio_jni CXX)
set(CMAKE_CXX_STANDARD 17)
set(CORE ${CMAKE_CURRENT_SOURCE_DIR}/../../../../../core)
add_library(vcstudio SHARED
    jni.cpp
    ${CORE}/src/Addon.cpp ${CORE}/src/Json.cpp ${CORE}/src/Png.cpp ${CORE}/src/Project.cpp
    ${CORE}/src/Serialize.cpp ${CORE}/src/Validate.cpp ${CORE}/src/Zip.cpp)
target_include_directories(vcstudio PRIVATE ${CORE}/include)
target_link_libraries(vcstudio z log)
