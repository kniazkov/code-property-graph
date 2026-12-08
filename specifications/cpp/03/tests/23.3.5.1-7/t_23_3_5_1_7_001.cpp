#include <cassert>
#include <bitset>
#include <string>

int main() {
    std::bitset<8> b(std::string("11"));
    assert(b[0] && b[1]);
    assert(!b[2]);
    assert(!b[7]);
    return 0;
}
