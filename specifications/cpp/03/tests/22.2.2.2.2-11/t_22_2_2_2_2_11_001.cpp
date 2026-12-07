#include <cassert>
#include <sstream>

int main() {
    std::ostringstream out;
    out.precision(3);
    out << 1.23456;
    assert(out.str() == "1.23");
    return 0;
}
