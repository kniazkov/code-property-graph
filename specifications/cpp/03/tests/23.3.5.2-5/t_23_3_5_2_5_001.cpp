#include <cassert>
#include <bitset>

int main() {
    std::bitset<4> a(0x5UL);
    std::bitset<4> b(0x3UL);
    a ^= b;
    assert(a == std::bitset<4>(0x6UL));
    return 0;
}
