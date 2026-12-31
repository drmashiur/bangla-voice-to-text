cmake_minimum_required(VERSION 3.22)
project(voicetext C)

if(ANDROID_ABI STREQUAL "arm64-v8a")
    set(RUST_TRIPLE aarch64-linux-android)
elseif(ANDROID_ABI STREQUAL "x86_64")
    set(RUST_TRIPLE x86_64-linux-android)
else()
    message(FATAL_ERROR "Unsupported ABI: ${ANDROID_ABI}")
endif()

set(TINYASR_DIR ${CMAKE_CURRENT_SOURCE_DIR}/../../../../third_party/tinyasr)
set(TINYASR_LIB ${TINYASR_DIR}/target/${RUST_TRIPLE}/release/libtinyasr.a)
if(NOT EXISTS ${TINYASR_LIB})
    message(FATAL_ERROR "Missing ${TINYASR_LIB}. Run ./setup.sh first.")
endif()

add_library(tinyasr STATIC IMPORTED)
set_target_properties(tinyasr PROPERTIES IMPORTED_LOCATION ${TINYASR_LIB})

add_library(tinyasr_jni SHARED tinyasr_jni.c)
target_include_directories(tinyasr_jni PRIVATE ${TINYASR_DIR}/include)
target_link_libraries(tinyasr_jni tinyasr log m dl)
target_link_options(tinyasr_jni PRIVATE -Wl,-z,max-page-size=16384)
