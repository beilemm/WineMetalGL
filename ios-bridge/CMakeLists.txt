cmake_minimum_required(VERSION 3.24)
project(WineMetalGLBridge LANGUAGES C CXX OBJCXX ASM)

set(CMAKE_OSX_DEPLOYMENT_TARGET "17.0" CACHE STRING "Minimum iOS deployment target")
set(CMAKE_OSX_ARCHITECTURES "arm64" CACHE STRING "iOS architecture" FORCE)
set(CMAKE_CXX_STANDARD 20)

set(WMGL_CORE_DYLIB "" CACHE FILEPATH "Path to the iOS build of libwinemetalgl.dylib")
if(NOT WMGL_CORE_DYLIB)
    message(FATAL_ERROR "Pass -DWMGL_CORE_DYLIB=/path/to/libwinemetalgl.dylib")
endif()
set(WMGL_REGISTRY "${CMAKE_CURRENT_SOURCE_DIR}/../third_party/khronos/gl.xml")

if(NOT EXISTS "$ENV{JAVA_HOME}/include/jni.h")
    message(FATAL_ERROR "Set JAVA_HOME to a JDK (jni.h is needed)")
endif()

find_package(Python3 REQUIRED COMPONENTS Interpreter)
set(GEN_DIR "${CMAKE_CURRENT_BINARY_DIR}/generated")
file(MAKE_DIRECTORY "${GEN_DIR}")
add_custom_command(
    OUTPUT "${GEN_DIR}/gl_names.gen.h" "${GEN_DIR}/gl_exports.gen.S"
    COMMAND "${Python3_EXECUTABLE}" "${CMAKE_CURRENT_SOURCE_DIR}/tools/generate_gl_exports.py"
            "${WMGL_REGISTRY}" "${GEN_DIR}"
    DEPENDS "${CMAKE_CURRENT_SOURCE_DIR}/tools/generate_gl_exports.py" "${WMGL_REGISTRY}"
    COMMENT "Generating the OpenGL entry points")

add_library(winemetalgl_gl SHARED
    src/bridge.mm
    src/slow_path.S
    "${GEN_DIR}/gl_exports.gen.S"
    "${GEN_DIR}/gl_names.gen.h")
target_include_directories(winemetalgl_gl PRIVATE
    "${CMAKE_CURRENT_SOURCE_DIR}/../include" "${GEN_DIR}"
    "$ENV{JAVA_HOME}/include" "$ENV{JAVA_HOME}/include/darwin")
target_compile_options(winemetalgl_gl PRIVATE $<$<COMPILE_LANGUAGE:OBJCXX>:-fobjc-arc>)
target_link_libraries(winemetalgl_gl PRIVATE "${WMGL_CORE_DYLIB}"
    "-framework Foundation" "-framework UIKit" "-framework QuartzCore" "-framework CoreGraphics")
target_link_options(winemetalgl_gl PRIVATE
    "LINKER:-exported_symbols_list,${CMAKE_CURRENT_SOURCE_DIR}/exports.txt"
    "LINKER:-rpath,@loader_path")
set_target_properties(winemetalgl_gl PROPERTIES
    OUTPUT_NAME "winemetalgl_gl" PREFIX "lib" INSTALL_NAME_DIR "@rpath")
