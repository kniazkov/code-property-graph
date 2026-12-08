#include <cassert>
#include <bitset>
#include <sstream>

int main() {
    std::istringstream is("11");
    std::bitset<2> b;
    std::istream& r = (is >> b);
    assert(&r == &is);
    return 0;
}
