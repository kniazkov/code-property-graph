#include <cassert>
#include <bitset>

int main() {
    std::bitset<4> b(0x5UL);
    assert(b.count() == 2);
    return 0;
}
