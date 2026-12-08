#include <cassert>
#include <bitset>

int main() {
    std::bitset<4> a(0x2UL);
    assert(a.test(1));
    return 0;
}
