#include <cassert>
#include <bitset>

int main() {
    std::bitset<4> a;
    std::bitset<4>& r = a.set(1, true);
    assert(&r == &a);
    return 0;
}
