#include <cassert>
#include <bitset>

int main() {
    std::bitset<4> a(0x1UL);
    a.flip(1);
    assert(a == std::bitset<4>(0x3UL));
    a.flip(1);
    assert(a == std::bitset<4>(0x1UL));
    return 0;
}
