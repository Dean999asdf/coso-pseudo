cmake_minimum_required(VERSION 3.16)
project(coso_rgbd_adapter LANGUAGES CXX)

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

# Optional compile-only validation of the real libfreenect2 v0.2.0 headers.
# This does not need a Kinect connected and does not claim runtime validation.
set(LIBFREENECT2_INCLUDE_DIR "" CACHE PATH "libfreenect2 include directory")
set(LIBFREENECT2_GENERATED_INCLUDE_DIR "" CACHE PATH
    "Directory containing generated libfreenect2/config.h (usually libfreenect2 build root)")
if(LIBFREENECT2_INCLUDE_DIR)
    add_library(libfreenect2_capture_compile OBJECT
        tests/Libfreenect2CaptureCompile.cpp)
    target_link_libraries(libfreenect2_capture_compile PRIVATE coso_rgbd_headers)
    target_include_directories(libfreenect2_capture_compile PRIVATE
        ${LIBFREENECT2_INCLUDE_DIR})
    if(LIBFREENECT2_GENERATED_INCLUDE_DIR)
        target_include_directories(libfreenect2_capture_compile PRIVATE
            ${LIBFREENECT2_GENERATED_INCLUDE_DIR})
    endif()
    if(MSVC)
        target_compile_options(libfreenect2_capture_compile PRIVATE /W4 /WX /UNDEBUG)
    else()
        target_compile_options(libfreenect2_capture_compile PRIVATE
            -Wall -Wextra -Wpedantic -Werror -UNDEBUG)
    endif()
endif()

# Optional linked/live device probe. This target is enabled only when the
# actual import library path is supplied; no library names are guessed.
set(LIBFREENECT2_LIBRARY "" CACHE FILEPATH "Path to the built freenect2 import library")
set(LIBFREENECT2_RUNTIME_DIR "" CACHE PATH
    "Directory containing freenect2.dll and its runtime dependency DLLs")
if(LIBFREENECT2_INCLUDE_DIR AND LIBFREENECT2_LIBRARY)
    add_executable(libfreenect2_device_probe
        tests/Libfreenect2DeviceProbe.cpp)
    target_link_libraries(libfreenect2_device_probe PRIVATE
        coso_rgbd_headers "${LIBFREENECT2_LIBRARY}")
    target_include_directories(libfreenect2_device_probe PRIVATE
        "${LIBFREENECT2_INCLUDE_DIR}")
    if(LIBFREENECT2_GENERATED_INCLUDE_DIR)
        target_include_directories(libfreenect2_device_probe PRIVATE
            "${LIBFREENECT2_GENERATED_INCLUDE_DIR}")
    endif()
    if(MSVC)
        target_compile_options(libfreenect2_device_probe PRIVATE /W4)
    else()
        target_compile_options(libfreenect2_device_probe PRIVATE
            -Wall -Wextra -Wpedantic)
    endif()

    if(LIBFREENECT2_RUNTIME_DIR)
        if(NOT IS_DIRECTORY "${LIBFREENECT2_RUNTIME_DIR}")
            message(FATAL_ERROR
                "LIBFREENECT2_RUNTIME_DIR does not exist: ${LIBFREENECT2_RUNTIME_DIR}")
        endif()
        file(GLOB LIBFREENECT2_RUNTIME_DLLS
            CONFIGURE_DEPENDS "${LIBFREENECT2_RUNTIME_DIR}/*.dll")
        foreach(runtime_dll IN LISTS LIBFREENECT2_RUNTIME_DLLS)
            add_custom_command(TARGET libfreenect2_device_probe POST_BUILD
                COMMAND ${CMAKE_COMMAND} -E copy_if_different
                    "${runtime_dll}" "$<TARGET_FILE_DIR:libfreenect2_device_probe>")
        endforeach()
    endif()
endif()


# Optional live registration diagnostic. It exercises libfreenect2's
# factory-parameter Registration API; it does not assert FaceShift calibration
# compatibility.
if(LIBFREENECT2_INCLUDE_DIR AND LIBFREENECT2_LIBRARY)
    add_executable(libfreenect2_registration_probe
        tests/Libfreenect2RegistrationProbe.cpp)
    target_link_libraries(libfreenect2_registration_probe PRIVATE
        coso_rgbd_headers "${LIBFREENECT2_LIBRARY}")
    target_include_directories(libfreenect2_registration_probe PRIVATE
        "${LIBFREENECT2_INCLUDE_DIR}")
    if(LIBFREENECT2_GENERATED_INCLUDE_DIR)
        target_include_directories(libfreenect2_registration_probe PRIVATE
            "${LIBFREENECT2_GENERATED_INCLUDE_DIR}")
    endif()
    if(MSVC)
        target_compile_options(libfreenect2_registration_probe PRIVATE /W4)
    else()
        target_compile_options(libfreenect2_registration_probe PRIVATE
            -Wall -Wextra -Wpedantic)
    endif()

    if(LIBFREENECT2_RUNTIME_DIR)
        file(GLOB LIBFREENECT2_REGISTRATION_RUNTIME_DLLS
            CONFIGURE_DEPENDS "${LIBFREENECT2_RUNTIME_DIR}/*.dll")
        foreach(runtime_dll IN LISTS LIBFREENECT2_REGISTRATION_RUNTIME_DLLS)
            add_custom_command(TARGET libfreenect2_registration_probe POST_BUILD
                COMMAND ${CMAKE_COMMAND} -E copy_if_different
                    "${runtime_dll}"
                    "$<TARGET_FILE_DIR:libfreenect2_registration_probe>")
        endforeach()
    endif()
endif()
