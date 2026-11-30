cmake_minimum_required(VERSION 3.22.1)
project(scambluetooth_audio LANGUAGES CXX)

set(CMAKE_CXX_STANDARD 20)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

find_package(oboe REQUIRED CONFIG)

add_library(scambluetooth_audio SHARED
    AudioEngine.cpp
    jni_bridge.cpp
)

target_include_directories(scambluetooth_audio PRIVATE
    ${CMAKE_CURRENT_SOURCE_DIR}
)

target_link_libraries(scambluetooth_audio
    oboe::oboe
    android
    log
)
