#include <cassert>
#include <bitset>

int main() {
    std::bitset<4> a;
    std::bitset<4>& r = a.set();
    assert(&r == &a);
    return 0;
}
