#include <cassert>
#include <complex>

int main() {
    std::complex<double> c(4.0, 6.0);
    c /= 2.0;
    assert(c.real() == 2.0);
    assert(c.imag() == 3.0);
    return 0;
}
