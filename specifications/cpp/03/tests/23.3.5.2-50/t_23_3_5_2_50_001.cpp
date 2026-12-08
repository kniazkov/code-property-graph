#include <cassert>
#include <bitset>

int main() {
    std::bitset<4> a;
    a[0] = true;
    assert(a[0]);
    return 0;
}
