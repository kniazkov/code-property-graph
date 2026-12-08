#include <cassert>
#include <bitset>

int main() {
    std::bitset<4> a(0x1UL);
    a <<= 1;
    assert(a == std::bitset<4>(0x2UL));
    return 0;
}
