#include <cassert>
#include <bitset>

int main() {
    std::bitset<4> a(0xFUL);
    std::bitset<4> b(0x5UL);
    std::bitset<4>& r = (a &= b);
    assert(&r == &a);
    return 0;
}
