#include <cassert>
#include <bitset>
#include <sstream>

int main() {
    std::istringstream is("x");
    std::bitset<4> b;
    is >> b;
    assert(is.fail());
    return 0;
}
