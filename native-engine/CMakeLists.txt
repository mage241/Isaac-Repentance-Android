cmake_minimum_required(VERSION 3.22)
project(isaac_native_engine LANGUAGES CXX)

set(CMAKE_CXX_STANDARD 20)
set(CMAKE_CXX_STANDARD_REQUIRED ON)
set(CMAKE_CXX_EXTENSIONS OFF)

add_library(isaac_engine STATIC src/world.cpp)
target_include_directories(isaac_engine PUBLIC include)
set_target_properties(isaac_engine PROPERTIES POSITION_INDEPENDENT_CODE ON)
target_compile_options(isaac_engine PRIVATE
    $<$<CXX_COMPILER_ID:Clang,GNU>:-Wall;-Wextra;-Wpedantic;-Werror>
)

if(ANDROID)
    add_library(isaac_android SHARED src/android_jni.cpp)
    target_link_libraries(isaac_android PRIVATE isaac_engine log)
    target_compile_options(isaac_android PRIVATE
        $<$<CXX_COMPILER_ID:Clang,GNU>:-Wall;-Wextra;-Wpedantic>
    )
endif()

include(CTest)
if(BUILD_TESTING AND NOT ANDROID)
    add_executable(isaac_engine_tests tests/world_tests.cpp)
    target_link_libraries(isaac_engine_tests PRIVATE isaac_engine)
    add_test(NAME isaac_engine_tests COMMAND isaac_engine_tests)
endif()
