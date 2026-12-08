#include <cassert>
#include <complex>

int main() {
    std::complex<double> c(1.0, 2.0);
    std::complex<double> d = std::conj(c);
    assert(d.real() == 1.0);
    assert(d.imag() == -2.0);
    return 0;
}
