cmake_minimum_required(VERSION 3.22.1)
project(rahash C)

# libchdr reads CHD disc images; static, without its tests.
set(BUILD_SHARED_LIBS OFF CACHE BOOL "" FORCE)
set(CHDR_WANT_TESTS OFF CACHE BOOL "" FORCE)
set(INSTALL_STATIC_LIBS OFF CACHE BOOL "" FORCE)
add_subdirectory(third_party/libchdr EXCLUDE_FROM_ALL)

# RetroAchievements' own hashing (rcheevos rhash), so game hashes match the emulators'.
set(RC third_party/rcheevos)
add_library(rahash SHARED
    rahash.c
    ${RC}/src/rhash/hash.c
    ${RC}/src/rhash/hash_disc.c
    ${RC}/src/rhash/hash_rom.c
    ${RC}/src/rhash/hash_zip.c
    ${RC}/src/rhash/cdreader.c
    ${RC}/src/rhash/md5.c
    ${RC}/src/rc_compat.c)
# 3DS hashing needs console keys we do not have.
target_compile_definitions(rahash PRIVATE RC_HASH_NO_ENCRYPTED)
target_include_directories(rahash PRIVATE ${RC}/include ${RC}/src third_party/libchdr/include)
target_link_libraries(rahash chdr-static log)
