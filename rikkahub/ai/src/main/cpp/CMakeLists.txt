cmake_minimum_required(VERSION 3.22.1)

project("llamacpp_jni")

# Build llama.cpp and ggml as static libraries inside the JNI shared library.
set(BUILD_SHARED_LIBS OFF CACHE BOOL "Build llama.cpp dependencies statically" FORCE)
set(LLAMA_BUILD_COMMON OFF CACHE BOOL "Disable llama.cpp common utilities" FORCE)
set(LLAMA_BUILD_TESTS OFF CACHE BOOL "Disable llama.cpp tests" FORCE)
set(LLAMA_BUILD_TOOLS OFF CACHE BOOL "Disable llama.cpp tools" FORCE)
set(LLAMA_BUILD_EXAMPLES OFF CACHE BOOL "Disable llama.cpp examples" FORCE)
set(LLAMA_BUILD_SERVER OFF CACHE BOOL "Disable llama.cpp server" FORCE)
set(LLAMA_BUILD_APP OFF CACHE BOOL "Disable llama.cpp app" FORCE)
set(LLAMA_OPENSSL OFF CACHE BOOL "Disable OpenSSL" FORCE)
set(LLAMA_BUILD_IS_DEV OFF CACHE BOOL "Use the tagged llama.cpp version" FORCE)
set(GGML_NATIVE OFF CACHE BOOL "Disable host CPU tuning for Android builds" FORCE)
set(GGML_OPENMP OFF CACHE BOOL "Disable OpenMP for Android builds" FORCE)
set(GGML_LLAMAFILE OFF CACHE BOOL "Disable llamafile backend" FORCE)
set(GGML_BACKEND_DL OFF CACHE BOOL "Disable dynamic ggml backends" FORCE)
set(GGML_BUILD_TESTS OFF CACHE BOOL "Disable ggml tests" FORCE)
set(GGML_BUILD_EXAMPLES OFF CACHE BOOL "Disable ggml examples" FORCE)
set(GGML_CPU ON CACHE BOOL "Build the CPU backend" FORCE)
set(GGML_CUDA OFF CACHE BOOL "Disable CUDA backend" FORCE)
set(GGML_HIP OFF CACHE BOOL "Disable HIP backend" FORCE)
set(GGML_MUSA OFF CACHE BOOL "Disable MUSA backend" FORCE)
set(GGML_VULKAN OFF CACHE BOOL "Disable Vulkan backend" FORCE)
set(GGML_WEBGPU OFF CACHE BOOL "Disable WebGPU backend" FORCE)
set(GGML_RPC OFF CACHE BOOL "Disable RPC backend" FORCE)
set(GGML_SYCL OFF CACHE BOOL "Disable SYCL backend" FORCE)
set(GGML_OPENVINO OFF CACHE BOOL "Disable OpenVINO backend" FORCE)
set(GGML_OPENCL OFF CACHE BOOL "Disable OpenCL backend" FORCE)
set(GGML_HEXAGON OFF CACHE BOOL "Disable Hexagon backend" FORCE)
set(GGML_ET OFF CACHE BOOL "Disable ET backend" FORCE)
set(GGML_VIRTGPU OFF CACHE BOOL "Disable VirtGPU backend" FORCE)
set(GGML_VIRTGPU_BACKEND OFF CACHE BOOL "Disable VirtGPU backend" FORCE)
set(GGML_BLAS OFF CACHE BOOL "Disable BLAS backend" FORCE)
set(GGML_ACCELERATE OFF CACHE BOOL "Disable Accelerate backend" FORCE)
set(ANDROID_SUPPORT_FLEXIBLE_PAGE_SIZES ON)

# Keep LTO out of Debug builds, including when reusing a CMake cache.
if (CMAKE_BUILD_TYPE STREQUAL "Debug")
    set(GGML_LTO OFF CACHE BOOL "ggml: enable link time optimization" FORCE)
    set(CMAKE_INTERPROCEDURAL_OPTIMIZATION OFF)
else()
    # CMake 3.22 selects the removed gold linker for IPO with this NDK toolchain.
    set(CMAKE_C_LINK_OPTIONS_IPO -fuse-ld=lld)
    set(CMAKE_CXX_LINK_OPTIONS_IPO -fuse-ld=lld)
    set(GGML_LTO ON CACHE BOOL "ggml: enable link time optimization" FORCE)
    set(CMAKE_INTERPROCEDURAL_OPTIMIZATION ON)
    add_compile_options(-ffunction-sections -fdata-sections)
    add_link_options(-Wl,--gc-sections)
endif()

add_subdirectory(third_party/llama.cpp)

# JNI smoke library retains its existing exported ABI reporting method.
add_library(llamacpp_jni SHARED
        jni_bootstrap.cpp
        llama_inference.cpp)

target_compile_features(llamacpp_jni PRIVATE cxx_std_17)

target_link_libraries(llamacpp_jni
        llama
        log)
