#include <cassert>
#include <bitset>

int main() {
    std::bitset<4> a(0x4UL);
    std::bitset<4> c = a >> 1;
    assert(c == std::bitset<4>(0x2UL));
    return 0;
}
