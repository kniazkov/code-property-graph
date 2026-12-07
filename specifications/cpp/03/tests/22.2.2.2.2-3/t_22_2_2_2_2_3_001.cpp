#include <cassert>
#include <sstream>

int main() {
    std::ostringstream out;
    out.setf(std::ios_base::scientific, std::ios_base::floatfield);
    out.precision(1);
    out << 1000.0;
    assert(out.str() == "1.0e+03");
    return 0;
}
