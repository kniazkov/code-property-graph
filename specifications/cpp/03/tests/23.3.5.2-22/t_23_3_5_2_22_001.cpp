#include <cassert>
#include <bitset>

int main() {
    std::bitset<4> a;
    a.set();
    std::bitset<4>& r = a.reset(1);
    assert(&r == &a);
    return 0;
}
