#include <cassert>
#include <bitset>
#include <sstream>

int main() {
    std::istringstream is("1010");
    std::bitset<4> b;
    is >> b;
    assert(b.count() == 2);
    return 0;
}
