#include <cassert>
#include <bitset>

int main() {
    std::bitset<4> a;
    a.flip(1);
    assert(a[1]);
    return 0;
}
