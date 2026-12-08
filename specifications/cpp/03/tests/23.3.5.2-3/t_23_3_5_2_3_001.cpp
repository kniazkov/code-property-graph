#include <cassert>
#include <bitset>

int main() {
    std::bitset<4> a(0x1UL);
    std::bitset<4> b(0x4UL);
    a |= b;
    assert(a == std::bitset<4>(0x5UL));
    return 0;
}
