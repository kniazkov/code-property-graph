#include <cassert>
#include <complex>
#include <sstream>
#include <string>

int main() {
    std::ostringstream os;
    os << std::complex<double>(1.0, 2.0);
    assert(os.str() == "(1,2)");
    return 0;
}
