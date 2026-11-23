cmake_minimum_required(VERSION 3.22.1)
project(isaac_native_engine LANGUAGES CXX)

add_library(isaac_engine SHARED native_engine.cpp)

find_library(ANDROID_LOG_LIB log)
find_library(ANDROID_GLES2_LIB GLESv2)

target_link_libraries(isaac_engine PRIVATE ${ANDROID_GLES2_LIB} ${ANDROID_LOG_LIB})
