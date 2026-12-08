#include <cassert>
#include <bitset>

int main() {
    const std::bitset<4> a(0x2UL);
    assert(a[1] == a.test(1));
    return 0;
}
