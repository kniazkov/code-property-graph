#include <cassert>
#include <complex>

int main() {
    std::complex<double> a(1.0, 2.0);
    std::complex<double> b(1.0, 1.0);
    std::complex<double> c = a / b;
    assert(c.real() == 1.5);
    assert(c.imag() == 0.5);
    return 0;
}
