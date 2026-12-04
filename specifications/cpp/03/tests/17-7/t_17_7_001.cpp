#include <cassert>
#include <sstream>
#include <string>

int main() {
    std::ostringstream out;
    out << 42;
    assert(out.str() == std::string("42"));
    return 0;
}
