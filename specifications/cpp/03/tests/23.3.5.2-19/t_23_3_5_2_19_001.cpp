#include <cassert>
#include <bitset>

int main() {
    std::bitset<4> a;
    a.set();
    a.reset(1);
    assert(!a[1]);
    return 0;
}
