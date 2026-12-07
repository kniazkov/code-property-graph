#include <cassert>
#include <sstream>

int main() {
    std::ostringstream out;
    out.setf(std::ios_base::left, std::ios_base::adjustfield);
    out.width(4);
    out << 7;
    assert(out.str() == "7   ");
    return 0;
}
