#include <cassert>
#include <bitset>

int main() {
    std::bitset<4> a;
    a[1] = true;
    assert(a.test(1));
    return 0;
}
