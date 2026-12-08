#include <cassert>
#include <bitset>

int main() {
    std::bitset<4> a;
    a[2] = true;
    assert(a.test(2));
    assert(a[2]);
    return 0;
}
