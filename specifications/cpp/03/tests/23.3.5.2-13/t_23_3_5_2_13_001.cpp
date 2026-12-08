#include <cassert>
#include <bitset>

int main() {
    std::bitset<4> a;
    a.set(1, true);
    assert(a[1]);
    return 0;
}
