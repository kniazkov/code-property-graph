#include <cassert>
#include <bitset>
#include <string>

int main() {
    std::bitset<4> b(std::string("1010"));
    assert(!b[0]);
    assert(b[1]);
    assert(!b[2]);
    assert(b[3]);
    return 0;
}
