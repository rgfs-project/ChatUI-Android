cmake_minimum_required(VERSION 3.22)
project(chatui_llama LANGUAGES C CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

# llama.cpp, pinned to a release. Set LLAMA_SOURCE_DIR to build from a local checkout instead.
set(LLAMA_TAG b12950)
include(FetchContent)
if(LLAMA_SOURCE_DIR)
    FetchContent_Declare(llama SOURCE_DIR ${LLAMA_SOURCE_DIR})
else()
    FetchContent_Declare(llama
        GIT_REPOSITORY https://github.com/ggml-org/llama.cpp.git
        GIT_TAG ${LLAMA_TAG}
        GIT_SHALLOW TRUE)
endif()

# Only the library: no tools, examples, tests, server or network code.
set(LLAMA_BUILD_TESTS OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_EXAMPLES OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_TOOLS OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_SERVER OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_APP OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_COMMON OFF CACHE BOOL "" FORCE)
set(LLAMA_CURL OFF CACHE BOOL "" FORCE)
set(LLAMA_OPENSSL OFF CACHE BOOL "" FORCE)
# CPU variants for every arm64 generation, chosen at run time (as llama.cpp's own Android example does).
set(GGML_NATIVE OFF CACHE BOOL "" FORCE)
set(GGML_BACKEND_DL ON CACHE BOOL "" FORCE)
set(GGML_CPU_ALL_VARIANTS ON CACHE BOOL "" FORCE)
set(GGML_LLAMAFILE OFF CACHE BOOL "" FORCE)
if(ANDROID)
    set(GGML_OPENMP ON CACHE BOOL "" FORCE)
    set(GGML_CPU_KLEIDIAI ON CACHE BOOL "" FORCE)
endif()
set(BUILD_SHARED_LIBS ON CACHE BOOL "" FORCE)

FetchContent_MakeAvailable(llama)

add_library(chatui_llama SHARED llama_jni.cpp)
if(ANDROID)
    target_link_libraries(chatui_llama llama ggml android log)
    # 16 KB pages (Android 15+ devices).
    target_link_options(chatui_llama PRIVATE "-Wl,-z,max-page-size=16384")
else()
    # A desktop build, for testing the bridge with a real model (see LlamaHostTest).
    find_package(JNI REQUIRED)
    target_include_directories(chatui_llama PRIVATE ${JNI_INCLUDE_DIRS})
    target_link_libraries(chatui_llama llama ggml)
endif()
