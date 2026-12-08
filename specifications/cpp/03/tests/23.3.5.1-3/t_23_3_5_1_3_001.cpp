#include <cassert>
#include <bitset>
#include <string>

int main() {
    std::bitset<4> b(std::string("1010"), 0);
    assert(b.size() == 4);
    return 0;
}
