#include <cassert>
#include <bitset>

int main() {
    std::bitset<4> a;
    a.set(2, true);
    assert(a[2]);
    a.set(2, false);
    assert(!a[2]);
    return 0;
}
