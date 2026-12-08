#include <cassert>
#include <bitset>

int main() {
    std::bitset<4> a(0x2UL);
    assert(a.test(1));
    assert(!a.test(0));
    return 0;
}
