#include <cassert>
#include <bitset>

int main() {
    std::bitset<4> a;
    a.set();
    a.reset();
    assert(a.none());
    return 0;
}
