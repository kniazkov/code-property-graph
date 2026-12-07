#include <cassert>
#include <sstream>

int main() {
    std::ostringstream out;
    out.setf(std::ios_base::fixed, std::ios_base::floatfield);
    out.precision(2);
    out << 1.5;
    assert(out.str() == "1.50");
    return 0;
}
