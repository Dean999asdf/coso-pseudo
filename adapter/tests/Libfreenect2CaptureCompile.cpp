#include "../Libfreenect2Capture.hpp"

#include <type_traits>

static_assert(!std::is_copy_constructible<coso::rgbd::Libfreenect2Capture>::value,
              "capture owns a device session and must not be copied");
static_assert(!std::is_copy_assignable<coso::rgbd::Libfreenect2Capture>::value,
              "capture owns a device session and must not be copy-assigned");

int coso_libfreenect2_capture_header_compile_probe() {
    return 0;
}
