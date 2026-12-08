#include <cassert>
#include <complex>

int main() {
    std::complex<double> a(1.0, 2.0);
    a /= std::complex<double>(1.0, 1.0);
    assert(a.real() == 1.5);
    assert(a.imag() == 0.5);
    return 0;
}
