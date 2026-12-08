#include <cassert>
#include <complex>

int main() {
    std::complex<double> a(5.0, 6.0);
    std::complex<double> b(1.0, 2.0);
    std::complex<double> c = a - b;
    assert(c.real() == 4.0);
    assert(c.imag() == 4.0);
    return 0;
}
