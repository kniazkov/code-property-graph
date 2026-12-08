#include <cassert>
#include <bitset>

int main() {
    std::bitset<4> a(0xFUL);
    std::bitset<4> b(0x5UL);
    a &= b;
    assert(a == std::bitset<4>(0x5UL));
    return 0;
}
