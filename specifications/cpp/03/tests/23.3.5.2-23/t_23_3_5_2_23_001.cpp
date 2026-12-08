#include <cassert>
#include <bitset>

int main() {
    std::bitset<4> a(0x0UL);
    std::bitset<4> c = ~a;
    assert(c.count() == 4);
    return 0;
}
