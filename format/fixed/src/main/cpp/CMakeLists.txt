cmake_minimum_required(VERSION 3.22)
project(deftpages LANGUAGES C CXX)
set(CMAKE_POSITION_INDEPENDENT_CODE ON)
set(CMAKE_CXX_STANDARD 20)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

# All codec dependencies come from the locked source archive or the Android NDK.
set(FETCHCONTENT_FULLY_DISCONNECTED ON CACHE BOOL "" FORCE)
foreach(lib FREETYPE JPEG ABSL HARFBUZZ ICU)
    set(PDFIUM_USE_SYSTEM_${lib} OFF CACHE BOOL "" FORCE)
endforeach()
set(PDFIUM_USE_SYSTEM_ZLIB ON CACHE BOOL "" FORCE)
set(PDFIUM_BUILD_TESTS OFF CACHE BOOL "" FORCE)
set(PDFIUM_BUILD_SHARED OFF CACHE BOOL "" FORCE)
add_subdirectory("${PDF_SOURCE}" "${CMAKE_CURRENT_BINARY_DIR}/pdfium" EXCLUDE_FROM_ALL)

target_sources(pdfium PRIVATE "${CMAKE_CURRENT_SOURCE_DIR}/pdf_xmp.cpp")

set(djvu_dir "${DJVU_SOURCE}/libdjvu")
file(GLOB djvu_sources CONFIGURE_DEPENDS "${djvu_dir}/*.cpp")
# ddjvu's filename transport otherwise services requests for unrelated local files.
# Keep its efficient seekable DataPool for the one file granted through SAF.
list(REMOVE_ITEM djvu_sources "${djvu_dir}/ddjvuapi.cpp")
file(READ "${djvu_dir}/ddjvuapi.cpp" djvu_api)
set(allow_local "if (doc && url.is_local_file_url())")
string(FIND "${djvu_api}" "${allow_local}" match)
if(match LESS 0)
    message(FATAL_ERROR "Review the DjVuLibre local transport before updating its source pin")
endif()
string(REPLACE "${allow_local}" "if (doc && url == doc->get_init_url() && url.is_local_file_url())" djvu_api "${djvu_api}")
file(WRITE "${CMAKE_CURRENT_BINARY_DIR}/ddjvuapi.cpp" "${djvu_api}")
add_library(deftdjvu STATIC ${djvu_sources} "${CMAKE_CURRENT_BINARY_DIR}/ddjvuapi.cpp")
target_include_directories(deftdjvu PUBLIC "${djvu_dir}")
target_compile_definitions(deftdjvu PRIVATE
    UNIX=1 HAVE_PTHREAD=1 HAVE_NAMESPACES=1 HAVE_EXCEPTIONS=1 HAVE_STDINCLUDES=1
    HAVE_STDINT_H=1 HAVE_INTTYPES_H=1 HAVE_STDDEF_H=1 HAVE_STDLIB_H=1
    HAVE_WCHAR_H=1 HAVE_MBSTATE_T=1 HAVE_SYS_TIME_H=1 HAVE_DIRENT_H=1
    HAVE_LONG_LONG_INT=1 HAVE_SNPRINTF=1 HAVE_VSNPRINTF=1 HAVE_STRERROR=1
    HAVE_INTEL_ATOMIC_BUILTINS=1 HAVE_GCCTLS=1 HAS_WCHAR=1 HAS_WCTYPE=1
    HAS_MBSTATE=1 HAS_MEMMAP=1 THREADMODEL=POSIXTHREADS DIR_DATADIR=""
    NEED_JPEG_DECODER=1 DJVULIBRE_VERSION="3.5.30.1")
set_target_properties(deftdjvu PROPERTIES CXX_STANDARD 14)
target_compile_options(deftdjvu PRIVATE -Wno-register -Wno-deprecated-declarations)
target_link_libraries(deftdjvu PRIVATE pdfium_dep::jpeg)

add_library(deftdoc STATIC pdf.cpp djvu.cpp)
target_link_libraries(deftdoc PUBLIC pdfium deftdjvu)
if(ANDROID)
    add_library(deftpages SHARED bridge.cpp)
    target_link_libraries(deftpages PRIVATE deftdoc jnigraphics log)
    target_link_options(deftpages PRIVATE "-Wl,--exclude-libs,ALL" "-Wl,-z,max-page-size=16384")
else()
    add_executable(deft_engine_smoke smoke.cpp)
    target_link_libraries(deft_engine_smoke PRIVATE deftdoc pthread)
endif()
