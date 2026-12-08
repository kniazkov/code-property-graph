#include <cassert>
#include <bitset>

int main() {
    std::bitset<4> a;
    std::bitset<4>& r = a.flip(1);
    assert(&r == &a);
    return 0;
}
