#include <cassert>
#include <sstream>

int main() {
    std::ostringstream out;
    out.setf(std::ios_base::internal, std::ios_base::adjustfield);
    out.setf(std::ios_base::showpos);
    out.width(4);
    out << 5;
    assert(out.str() == "+  5");
    return 0;
}
