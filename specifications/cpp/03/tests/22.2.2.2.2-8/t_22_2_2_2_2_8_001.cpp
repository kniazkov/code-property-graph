#include <cassert>
#include <sstream>

int main() {
    std::ostringstream out;
    out << 0.0001;
    assert(out.str() == "0.0001");
    return 0;
}
