#include <cassert>
#include <bitset>
#include <string>

int main() {
    std::bitset<8> b(std::string("101"));
    assert(b[0]);
    assert(!b[1]);
    assert(b[2]);
    return 0;
}
