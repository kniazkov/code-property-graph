#include <cassert>
#include <complex>

int main() {
    std::complex<double> c(0.0, 0.0);
    std::complex<double> r = std::sin(c);
    assert(r.real() == 0.0);
    assert(r.imag() == 0.0);
    return 0;
}
