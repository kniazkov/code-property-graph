#include <cassert>
#include <sstream>

int main() {
    std::ostringstream out;
    out << 42;
    assert(out.str() == "42");
    return 0;
}
