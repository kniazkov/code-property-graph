#include <cassert>
#include <bitset>

int main() {
    std::bitset<4> a(0x5UL);
    a.flip();
    assert(a == std::bitset<4>(0xAUL));
    return 0;
}
