#include <cassert>
#include <complex>

int main() {
    std::complex<double> c(0.0, 0.0);
    std::complex<double> r = std::cos(c);
    assert(r.real() == 1.0);
    assert(r.imag() == 0.0);
    return 0;
}
