# The part of llama.cpp that SKUI needs, as one library: the phone's processor and nothing else, and one kind of model.
# https://github.com/ggml-org/llama.cpp, commit 02d8662d58ebc41bbe364f57f7ec19f0e550c790, MIT licence, see LICENSE.
cmake_minimum_required(VERSION 3.18)
project(skui_llama C CXX)

# AGP builds SKUI as a debug build, and without this a model would think a hundred times slower.
set(CMAKE_BUILD_TYPE Release CACHE STRING "" FORCE)
set(CMAKE_C_STANDARD 11)
set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)
set(CMAKE_POSITION_INDEPENDENT_CODE ON)

set(G ${CMAKE_CURRENT_SOURCE_DIR}/ggml/src)
if (CMAKE_SYSTEM_PROCESSOR MATCHES "aarch64|arm64")
    set(ARCH arm)
    # Dot products, eight-bit matrices and half floats: every good phone since 2021 has them. SKUI asks the processor before it loads this.
    set(ARCH_FLAGS -march=armv8.2-a+dotprod+i8mm+fp16)
else ()
    set(ARCH x86)
    set(ARCH_FLAGS -mavx2 -mfma -mf16c -msse4.2)
endif ()

file(GLOB MODEL_SOURCES ${CMAKE_CURRENT_SOURCE_DIR}/src/*.cpp ${CMAKE_CURRENT_SOURCE_DIR}/src/models/*.cpp)
file(GLOB BASE_SOURCES ${G}/*.c ${G}/*.cpp)
file(GLOB CPU_SOURCES ${G}/ggml-cpu/*.c ${G}/ggml-cpu/*.cpp ${G}/ggml-cpu/tiled/*.cpp ${G}/ggml-cpu/arch/${ARCH}/*.c ${G}/ggml-cpu/arch/${ARCH}/*.cpp)

add_library(skui_cpu OBJECT ${CPU_SOURCES})
target_compile_options(skui_cpu PRIVATE ${ARCH_FLAGS})
add_library(skui_llama STATIC ${MODEL_SOURCES} ${BASE_SOURCES} $<TARGET_OBJECTS:skui_cpu>)

foreach (one skui_cpu skui_llama)
    target_include_directories(${one} PRIVATE ${CMAKE_CURRENT_SOURCE_DIR}/include ${CMAKE_CURRENT_SOURCE_DIR}/src ${CMAKE_CURRENT_SOURCE_DIR}/ggml/include ${G} ${G}/ggml-cpu)
    target_compile_definitions(${one} PRIVATE NDEBUG GGML_USE_CPU GGML_USE_CPU_REPACK GGML_SCHED_MAX_COPIES=1 _GNU_SOURCE _XOPEN_SOURCE=600)
    target_compile_options(${one} PRIVATE -O3 -w -ffunction-sections -fdata-sections -fvisibility=hidden)
endforeach ()

# The bridge is built here, too, so that whatever goes wrong with either of them is found out before SKUI itself is built.
add_library(skui_brain STATIC ${CMAKE_CURRENT_SOURCE_DIR}/../brain.cpp)
target_include_directories(skui_brain PRIVATE ${CMAKE_CURRENT_SOURCE_DIR}/include ${CMAKE_CURRENT_SOURCE_DIR}/ggml/include)
target_compile_options(skui_brain PRIVATE -O2 -w -fvisibility=hidden -ffunction-sections -fdata-sections)

# Put together once as the phone will have it. Should anything be missing, this is where it shows.
add_library(skui_probe SHARED ${CMAKE_CURRENT_SOURCE_DIR}/../brain_here.c)
target_link_libraries(skui_probe PRIVATE -Wl,--whole-archive skui_brain -Wl,--no-whole-archive skui_llama)
target_link_options(skui_probe PRIVATE -Wl,--gc-sections -Wl,--no-undefined -Wl,-z,max-page-size=16384)
set_target_properties(skui_probe PROPERTIES LINKER_LANGUAGE CXX)
find_package(Threads REQUIRED)
target_link_libraries(skui_probe PRIVATE Threads::Threads ${CMAKE_DL_LIBS} m)
if (ANDROID)
    target_link_libraries(skui_probe PRIVATE log)
endif ()
