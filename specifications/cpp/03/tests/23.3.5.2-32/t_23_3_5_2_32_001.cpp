#include <cassert>
#include <bitset>

int main() {
    std::bitset<8> b(5UL);
    assert(b.to_ulong() == 5UL);
    return 0;
}
