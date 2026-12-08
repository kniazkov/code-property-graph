#include <cassert>
#include <bitset>

int main() {
    std::bitset<4> a(0x1UL);
    std::bitset<4> expected = a;
    expected.flip();
    assert((~a) == expected);
    return 0;
}
