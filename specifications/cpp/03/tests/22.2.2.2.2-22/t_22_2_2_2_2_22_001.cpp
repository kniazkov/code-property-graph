#include <cassert>
#include <sstream>

int main() {
    std::ostringstream out;
    out << 123;
    assert(out.str() == "123");
    return 0;
}
