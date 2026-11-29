cmake_minimum_required(VERSION 3.16)
project(coso_rgbd_adapter_tests LANGUAGES CXX)

include(CTest)
if(NOT BUILD_TESTING)
    return()
endif()

add_library(coso_rgbd_headers INTERFACE)
target_include_directories(coso_rgbd_headers INTERFACE ${CMAKE_CURRENT_SOURCE_DIR})
target_compile_features(coso_rgbd_headers INTERFACE cxx_std_17)

function(coso_add_test target source)
    add_executable(${target} ${source})
    target_link_libraries(${target} PRIVATE coso_rgbd_headers)
    if(MSVC)
        target_compile_options(${target} PRIVATE /W4 /WX /UNDEBUG)
    else()
        target_compile_options(${target} PRIVATE -Wall -Wextra -Wpedantic -Werror -UNDEBUG)
    endif()
    add_test(NAME ${target} COMMAND ${target})
endfunction()

coso_add_test(frame_pair_synchronizer_tests
    tests/FramePairSynchronizerTests.cpp)
coso_add_test(timestamp_unwrapper32_tests
    tests/TimestampUnwrapper32Tests.cpp)
coso_add_test(faceshift_plane_converter_tests
    tests/FaceShiftPlaneConverterTests.cpp)
coso_add_test(faceshift_rgbd_planes_tests
    tests/FaceShiftRgbdPlanesTests.cpp)

# Optional validation against the user's installed libfreenect2 v0.2.0 SDK.
# Include-only mode compiles the listener test object without linking/running it.
# Supplying LIBFREENECT2_LIBRARY additionally enables the executable CTest.
set(LIBFREENECT2_INCLUDE_DIR "" CACHE PATH "libfreenect2 include directory")
set(LIBFREENECT2_LIBRARY "" CACHE FILEPATH "libfreenect2 library file")
if(LIBFREENECT2_INCLUDE_DIR)
    if(LIBFREENECT2_LIBRARY)
        add_executable(libfreenect2_listener_tests
            tests/Libfreenect2FrameListenerTests.cpp)
        target_link_libraries(libfreenect2_listener_tests PRIVATE
            coso_rgbd_headers ${LIBFREENECT2_LIBRARY})
        if(MSVC)
            target_compile_options(libfreenect2_listener_tests PRIVATE /W4 /WX /UNDEBUG)
        else()
            target_compile_options(libfreenect2_listener_tests PRIVATE
                -Wall -Wextra -Wpedantic -Werror -UNDEBUG)
        endif()
        target_include_directories(libfreenect2_listener_tests PRIVATE
            ${LIBFREENECT2_INCLUDE_DIR})
        add_test(NAME libfreenect2_listener_tests COMMAND libfreenect2_listener_tests)
    else()
        add_library(libfreenect2_listener_compile OBJECT
            tests/Libfreenect2FrameListenerTests.cpp)
        target_link_libraries(libfreenect2_listener_compile PRIVATE coso_rgbd_headers)
        target_include_directories(libfreenect2_listener_compile PRIVATE
            ${LIBFREENECT2_INCLUDE_DIR})
        if(MSVC)
            target_compile_options(libfreenect2_listener_compile PRIVATE /W4 /WX /UNDEBUG)
        else()
            target_compile_options(libfreenect2_listener_compile PRIVATE
                -Wall -Wextra -Wpedantic -Werror -UNDEBUG)
        endif()
    endif()
endif()
