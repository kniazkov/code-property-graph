#include <cassert>
#include <bitset>

int main() {
    std::bitset<4> a;
    std::bitset<4>& r = a.reset();
    assert(&r == &a);
    return 0;
}
