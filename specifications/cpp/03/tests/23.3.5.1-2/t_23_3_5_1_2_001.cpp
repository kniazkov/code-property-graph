#include <cassert>
#include <bitset>

int main() {
    std::bitset<8> b(3UL);
    assert(b[0]);
    assert(b[1]);
    assert(!b[2]);
    return 0;
}
