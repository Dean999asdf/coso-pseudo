#include "../FaceShiftBilinearMapEntry.hpp"

#include <cassert>
#include <cstddef>
#include <cstdint>
#include <type_traits>

int main() {
    using coso::faceshift::BilinearMapEntry;
    static_assert(sizeof(BilinearMapEntry) == 8, "binary layout");

    const BilinearMapEntry entry{12, 34, 64, 32, 16, 16};
    const auto* bytes = reinterpret_cast<const std::uint8_t*>(&entry);

    assert(bytes[0] == 12);
    assert(bytes[1] == 0);
    assert(bytes[2] == 34);
    assert(bytes[3] == 0);
    assert(bytes[4] == 64);
    assert(bytes[5] == 32);
    assert(bytes[6] == 16);
    assert(bytes[7] == 16);
    return 0;
}
