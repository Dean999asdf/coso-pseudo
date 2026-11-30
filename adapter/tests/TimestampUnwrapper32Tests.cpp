#include "../TimestampUnwrapper32.hpp"

#include <cassert>
#include <cstdint>

int main() {
    using coso::rgbd::TimestampUnwrapper32;

    TimestampUnwrapper32 clock;

    // First sample establishes the initial epoch.
    assert(clock.unwrap(0xfffffff0u) == 0xfffffff0LL);

    // A low raw value after wrap advances into the next 32-bit epoch.
    assert(clock.unwrap(0x00000010u) == 0x100000010LL);

    // A delayed callback from just before wrap maps backwards, but must not
    // move the shared high-water mark or corrupt the next stream timestamp.
    assert(clock.unwrap(0xfffffff8u) == 0xfffffff8LL);
    assert(clock.unwrap(0x00000020u) == 0x100000020LL);

    // Equal timestamps are stable and reset starts a fresh epoch.
    assert(clock.unwrap(0x00000020u) == 0x100000020LL);
    clock.reset();
    assert(clock.unwrap(7u) == 7LL);

    // A large forward step below the half-range remains unambiguous.
    assert(clock.unwrap(0x7fffffffu) == 0x7fffffffLL);
}
