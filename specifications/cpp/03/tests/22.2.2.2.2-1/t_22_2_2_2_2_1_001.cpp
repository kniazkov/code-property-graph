#include <cassert>
#include <sstream>

int main() {
    std::ostringstream out;
    out << 3.5;
    assert(out.str() == "3.5");
    return 0;
}
