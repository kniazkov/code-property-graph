#include <cassert>
#include <bitset>
#include <sstream>

int main() {
    std::bitset<4> b(5UL);
    std::ostringstream os;
    os << b;
    assert(os.str() == "0101");
    return 0;
}
