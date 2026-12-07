#include <cassert>
#include <sstream>

int main() {
    std::ostringstream out;
    out.width(5);
    out << 42;
    out << 7;
    assert(out.str() == "   427");
    return 0;
}
