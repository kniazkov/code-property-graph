#include <cassert>
#include <bitset>

int main() {
    std::bitset<4> a;
    assert(!a.any());
    a.set(2);
    assert(a.any());
    return 0;
}
