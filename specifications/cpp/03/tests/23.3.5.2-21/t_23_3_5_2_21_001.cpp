#include <cassert>
#include <bitset>

int main() {
    std::bitset<4> a;
    a.set();
    a.reset(2);
    assert(!a[2]);
    assert(a[0]);
    return 0;
}
