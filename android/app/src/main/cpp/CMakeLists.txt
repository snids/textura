# SPDX-License-Identifier: GPL-3.0-only
# Textura's sound, compiled from the repository's own sources (not copies):
#   firmware/src/textura.c (the FM-1 app, unchanged) through plugin/src/engine_unit.c (the desktop plugin's slot: the
#   app over web/web_hal.c, the HQ build with 16 lanes), plugin/src/bridge.c (the instance, its resampler), the
#   coroutine (plugin/src/coro), the engines (engines/*.c), android/core/tx_android.c (threads, MIDI timing, names),
#   and native-lib.cpp here (Oboe and JNI).
cmake_minimum_required(VERSION 3.22.1)
project("textura" C CXX ASM)

find_package(oboe REQUIRED CONFIG)

set(TX_ROOT "${CMAKE_CURRENT_SOURCE_DIR}/../../../../..")
file(GLOB TX_ENGINES "${TX_ROOT}/engines/*.c")

# The app's build switches, as the desktop plugin's (plugin/cmake/slots.cmake) with one slot (TXP_SLOTS 1).
set(TX_DEFS LN_HQ=1 SC_FREE_CNT=1 TX_LANE_FX=1 TX_MIX_SLOTS=16u TXP_SLOTS=1u "APP_VER=\"android\"")

add_library(textura_slot OBJECT "${TX_ROOT}/plugin/src/engine_unit.c")
target_compile_definitions(textura_slot PRIVATE TXP_SLOT=0 ${TX_DEFS})
target_include_directories(textura_slot PRIVATE "${TX_ROOT}/plugin/compat" "${TX_ROOT}/firmware/src"
        "${TX_ROOT}/firmware/gen" "${TX_ROOT}/engines" "${TX_ROOT}/web")
set_target_properties(textura_slot PROPERTIES POSITION_INDEPENDENT_CODE ON)

add_library(${CMAKE_PROJECT_NAME} SHARED
        native-lib.cpp
        "${TX_ROOT}/android/core/tx_android.c"
        "${TX_ROOT}/plugin/src/bridge.c"
        "${TX_ROOT}/plugin/src/coro/coro_arm64.S"
        ${TX_ENGINES}
        $<TARGET_OBJECTS:textura_slot>)
target_compile_definitions(${CMAKE_PROJECT_NAME} PRIVATE ${TX_DEFS})
target_include_directories(${CMAKE_PROJECT_NAME} PRIVATE "${TX_ROOT}/android/core" "${TX_ROOT}/plugin/src"
        "${TX_ROOT}/engines")

# The sound is always built optimised, debug builds too, so a debug run plays as the release does. -w: the firmware's
# and engines' own warnings are checked by the repository's tests (make tx-test, make android-core-test), not here.
set(TX_C_OPTS -O2 -std=gnu11 -ffp-contract=off -fvisibility=hidden -w)
target_compile_options(textura_slot PRIVATE ${TX_C_OPTS})
target_compile_options(${CMAKE_PROJECT_NAME} PRIVATE $<$<COMPILE_LANGUAGE:C>:${TX_C_OPTS}>)

target_link_libraries(${CMAKE_PROJECT_NAME}
        android
        log
        oboe::oboe)
