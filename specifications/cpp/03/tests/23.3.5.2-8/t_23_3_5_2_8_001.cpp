#include <cassert>
#include <bitset>

int main() {
    std::bitset<4> a(0x1UL);
    std::bitset<4>& r = (a <<= 1);
    assert(&r == &a);
    return 0;
}
