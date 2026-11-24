#pragma once

#include <algorithm>
#include <cstddef>
#include <cstdint>
#include <cstring>

namespace isaac::runtime {

struct J511PeReport {
    bool recognized;
    char variant;
    const char* message;
};

inline uint16_t readLe16(const uint8_t* p) noexcept {
    return static_cast<uint16_t>(p[0]) |
           static_cast<uint16_t>(static_cast<uint16_t>(p[1]) << 8);
}

inline uint32_t readLe32(const uint8_t* p) noexcept {
    return static_cast<uint32_t>(p[0]) |
           (static_cast<uint32_t>(p[1]) << 8) |
           (static_cast<uint32_t>(p[2]) << 16) |
           (static_cast<uint32_t>(p[3]) << 24);
}

/**
 * Identifies the two previously audited Repentance+ J511 PE32 layouts.
 * This is a format/version check only: it does not execute or modify the EXE.
 */
inline J511PeReport inspectJ511Pe(const uint8_t* data, size_t size) noexcept {
    if (data == nullptr || size < 0x40) {
        return {false, 0, "Executable is too small to contain a DOS header."};
    }
    if (data[0] != 'M' || data[1] != 'Z') {
        return {false, 0, "Selected file is not a Windows PE executable (MZ missing)."};
    }

    const uint32_t peOffset = readLe32(data + 0x3c);
    if (peOffset > size || size - peOffset < 24) {
        return {false, 0, "PE header offset is outside the executable."};
    }
    const uint8_t* pe = data + peOffset;
    if (std::memcmp(pe, "PE\0\0", 4) != 0) {
        return {false, 0, "Windows PE signature is missing."};
    }

    const uint16_t machine = readLe16(pe + 4);
    const uint16_t sections = readLe16(pe + 6);
    const uint32_t timestamp = readLe32(pe + 8);
    const uint16_t optionalSize = readLe16(pe + 20);
    const size_t optionalOffset = static_cast<size_t>(peOffset) + 24;
    if (machine != 0x014c) {
        return {false, 0, "Executable is not 32-bit x86 (PE machine mismatch)."};
    }
    if (optionalSize < 60 || optionalOffset > size || size - optionalOffset < optionalSize) {
        return {false, 0, "PE optional header is truncated."};
    }

    const uint8_t* optional = data + optionalOffset;
    const uint16_t magic = readLe16(optional);
    const uint32_t entryRva = readLe32(optional + 16);
    const uint32_t imageSize = readLe32(optional + 56);
    if (magic != 0x010b) {
        return {false, 0, "Executable is not PE32."};
    }
    if (timestamp != 0x6b01d5e1u) {
        return {false, 0, "PE timestamp does not match the audited J511 build."};
    }

    static constexpr char marker[] = "1.9.7.19.J511";
    const auto* begin = data;
    const auto* end = data + size;
    const auto* found = std::search(begin, end, marker, marker + sizeof(marker) - 1);
    if (found == end) {
        return {false, 0, "Repentance+ J511 version marker was not found."};
    }

    const bool variantA = sections == 5 && entryRva == 0x00710457u &&
                          imageSize == 0x00924000u;
    const bool variantB = sections == 6 && entryRva == 0x00924310u &&
                          imageSize == 0x00953000u;
    if (variantA) {
        return {true, 'A', "Recognized audited Repentance+ 1.9.7.19.J511 executable (layout A)."};
    }
    if (variantB) {
        return {true, 'B', "Recognized audited Repentance+ 1.9.7.19.J511 executable (layout B)."};
    }
    return {false, 0, "J511 version text found, but PE layout does not match either audited build."};
}

}  // namespace isaac::runtime
