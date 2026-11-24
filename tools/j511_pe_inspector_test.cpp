#include "j511_pe_inspector.h"

#include <cassert>
#include <cstdint>
#include <cstring>
#include <vector>

static void put16(std::vector<uint8_t>& b, size_t at, uint16_t v) {
    b[at] = static_cast<uint8_t>(v);
    b[at + 1] = static_cast<uint8_t>(v >> 8);
}

static void put32(std::vector<uint8_t>& b, size_t at, uint32_t v) {
    for (unsigned i = 0; i < 4; ++i) b[at + i] = static_cast<uint8_t>(v >> (8 * i));
}

static std::vector<uint8_t> makePe(uint16_t sections, uint32_t entry, uint32_t imageSize) {
    std::vector<uint8_t> b(0x300, 0);
    b[0] = 'M'; b[1] = 'Z';
    put32(b, 0x3c, 0x80);
    std::memcpy(b.data() + 0x80, "PE\0\0", 4);
    put16(b, 0x84, 0x014c);
    put16(b, 0x86, sections);
    put32(b, 0x88, 0x6b01d5e1u);
    put16(b, 0x94, 0xe0);
    const size_t opt = 0x98;
    put16(b, opt, 0x010b);
    put32(b, opt + 16, entry);
    put32(b, opt + 56, imageSize);
    std::memcpy(b.data() + 0x200, "1.9.7.19.J511", 13);
    return b;
}

int main() {
    auto a = makePe(5, 0x00710457u, 0x00924000u);
    auto b = makePe(6, 0x00924310u, 0x00953000u);
    auto ra = isaac::runtime::inspectJ511Pe(a.data(), a.size());
    auto rb = isaac::runtime::inspectJ511Pe(b.data(), b.size());
    assert(ra.recognized && ra.variant == 'A');
    assert(rb.recognized && rb.variant == 'B');

    a[0] = 0;
    assert(!isaac::runtime::inspectJ511Pe(a.data(), a.size()).recognized);
    assert(!isaac::runtime::inspectJ511Pe(nullptr, 0).recognized);
    return 0;
}
