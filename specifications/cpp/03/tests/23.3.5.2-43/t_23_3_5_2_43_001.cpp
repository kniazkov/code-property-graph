#include <cassert>
#include <bitset>

int main() {
    std::bitset<4> a;
    assert(a.none());
    a.set(0);
    assert(!a.none());
    return 0;
}
