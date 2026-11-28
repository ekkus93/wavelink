cmake_minimum_required(VERSION 3.22.1)
project(wavelink_opus LANGUAGES C CXX)
set(CMAKE_POSITION_INDEPENDENT_CODE ON)
include(FetchContent)
set(OPUS_BUILD_SHARED_LIBRARY OFF CACHE BOOL "" FORCE)
set(OPUS_BUILD_TESTING OFF CACHE BOOL "" FORCE)
set(OPUS_BUILD_PROGRAMS OFF CACHE BOOL "" FORCE)
set(OPUS_INSTALL_PKG_CONFIG_MODULE OFF CACHE BOOL "" FORCE)
set(OPUS_INSTALL_CMAKE_CONFIG_MODULE OFF CACHE BOOL "" FORCE)
# Official release archive and digest published by Xiph.org.
FetchContent_Declare(opus
    URL https://downloads.xiph.org/releases/opus/opus-1.5.2.tar.gz
    URL_HASH SHA256=65c1d2f78b9f2fb20082c38cbe47c951ad5839345876e46941612ee87f9a7ce1)
FetchContent_MakeAvailable(opus)
add_library(wavelink_opus SHARED opus_jni.cpp)
target_compile_features(wavelink_opus PRIVATE cxx_std_17)
target_link_libraries(wavelink_opus PRIVATE opus)
target_compile_options(wavelink_opus PRIVATE -Wall -Wextra -Werror)
