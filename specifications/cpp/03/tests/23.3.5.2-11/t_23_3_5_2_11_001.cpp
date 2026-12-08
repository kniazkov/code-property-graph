#include <cassert>
#include <bitset>

int main() {
    std::bitset<4> a;
    a.set();
    assert(a.count() == 4);
    return 0;
}
