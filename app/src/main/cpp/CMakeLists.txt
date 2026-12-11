cmake_minimum_required(VERSION 3.22.1)

project(qwenengine C CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)
set(CMAKE_CXX_EXTENSIONS OFF)

# llama.cpp 以子项目方式引入，仅保留推理库本体。
# 关闭测试、命令行工具、示例、服务端、统一二进制与多模态库，缩短编译时间。
set(BUILD_SHARED_LIBS OFF CACHE BOOL "llama.cpp 以静态库方式参与链接" FORCE)
set(LLAMA_BUILD_COMMON OFF CACHE BOOL "不构建 common 辅助库" FORCE)
set(LLAMA_BUILD_TESTS OFF CACHE BOOL "不构建测试目标" FORCE)
set(LLAMA_BUILD_TOOLS OFF CACHE BOOL "不构建命令行工具" FORCE)
set(LLAMA_BUILD_EXAMPLES OFF CACHE BOOL "不构建示例程序" FORCE)
set(LLAMA_BUILD_SERVER OFF CACHE BOOL "不构建服务端" FORCE)
set(LLAMA_BUILD_APP OFF CACHE BOOL "不构建统一二进制" FORCE)
set(LLAMA_BUILD_MTMD OFF CACHE BOOL "不构建多模态库" FORCE)
set(LLAMA_TOOLS_INSTALL OFF CACHE BOOL "不安装命令行工具" FORCE)
set(LLAMA_SUBPROCESS OFF CACHE BOOL "不启用子进程能力" FORCE)
set(LLAMA_OPENSSL OFF CACHE BOOL "不使用 OpenSSL" FORCE)
set(LLAMA_LLGUIDANCE OFF CACHE BOOL "不引入 LLGuidance 语法约束" FORCE)
set(LLAMA_CURL OFF CACHE BOOL "不使用 CURL 下载模型" FORCE)

# ggml 侧开关：关闭自带测试与示例，Android 无 OpenMP 运行库，关闭需要额外内核文件的 llamafile 路径。
set(GGML_BUILD_TESTS OFF CACHE BOOL "不构建 ggml 测试" FORCE)
set(GGML_BUILD_EXAMPLES OFF CACHE BOOL "不构建 ggml 示例" FORCE)
set(GGML_OPENMP OFF CACHE BOOL "Android 不提供 OpenMP 运行库" FORCE)
set(GGML_LLAMAFILE OFF CACHE BOOL "关闭 llamafile 内核以缩短编译时间" FORCE)
set(GGML_BACKEND_DL OFF CACHE BOOL "后端静态链接" FORCE)
set(GGML_NATIVE OFF CACHE BOOL "按目标 ABI 编译，不针对构建机器指令集优化" FORCE)
set(GGML_CCACHE OFF CACHE BOOL "构建机不启用 ccache" FORCE)
set(GGML_AVX512 OFF CACHE BOOL "关闭 AVX512，规避模拟器指令集差异" FORCE)
set(GGML_AVX512_VBMI OFF CACHE BOOL "关闭 AVX512-VBMI" FORCE)
set(GGML_AVX512_VNNI OFF CACHE BOOL "关闭 AVX512-VNNI" FORCE)
set(GGML_AVX512_BF16 OFF CACHE BOOL "关闭 AVX512-BF16" FORCE)

add_subdirectory(llama.cpp)

# JNI 桥接层：把 llama.cpp 的推理能力暴露给 Kotlin。
add_library(qwenengine SHARED
    ai_engine.cpp
    ai_engine_jni.cpp)

target_include_directories(qwenengine PRIVATE ${CMAKE_CURRENT_SOURCE_DIR})

target_compile_options(qwenengine PRIVATE -Wall -Wextra -O3)

find_library(log-lib log)

target_link_libraries(qwenengine PRIVATE llama ggml ${log-lib})
