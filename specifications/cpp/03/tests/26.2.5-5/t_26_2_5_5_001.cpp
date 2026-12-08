#include <cassert>
#include <complex>

int main() {
    std::complex<double> c(1.0, 2.0);
    c *= 2.0;
    assert(c.real() == 2.0);
    assert(c.imag() == 4.0);
    return 0;
}
