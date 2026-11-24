cmake_minimum_required(VERSION 3.22.1)
project(isaac_runtime LANGUAGES CXX)

add_library(isaac_runtime SHARED
    native_runtime.cpp
)

target_compile_features(isaac_runtime PRIVATE cxx_std_20)
target_compile_options(isaac_runtime PRIVATE -Wall -Wextra -Werror)
target_link_libraries(isaac_runtime PRIVATE android log)
