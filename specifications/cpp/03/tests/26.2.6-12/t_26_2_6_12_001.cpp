#include <cassert>
#include <complex>
#include <sstream>

int main() {
    std::istringstream is("(1,2)");
    std::complex<double> c;
    is >> c;
    assert(c.real() == 1.0);
    assert(c.imag() == 2.0);
    return 0;
}
