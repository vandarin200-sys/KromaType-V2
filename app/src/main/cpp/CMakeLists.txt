cmake_minimum_required(VERSION 3.22.1)
project(kroma_native LANGUAGES CXX)

set(CMAKE_CXX_STANDARD 20)
set(CMAKE_CXX_STANDARD_REQUIRED ON)
set(CMAKE_CXX_EXTENSIONS OFF)

add_library(kroma_native SHARED
    kroma_native.cpp
)

target_compile_options(kroma_native PRIVATE
    -O3
    -ffunction-sections
    -fdata-sections
    -fvisibility=hidden
    -Wall
    -Wextra
    -Wno-unused-parameter
)

target_link_options(kroma_native PRIVATE
    -Wl,--gc-sections
    -Wl,-z,max-page-size=16384
)

find_library(LOG_LIB log)
target_link_libraries(kroma_native PRIVATE
    ${LOG_LIB}
)
