#include <cassert>
#include <sstream>

int main() {
    std::ostringstream out;
    out << 2.5L;
    assert(out.str() == "2.5");
    return 0;
}
