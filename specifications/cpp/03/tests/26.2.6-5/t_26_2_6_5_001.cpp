#include <cassert>
#include <complex>

int main() {
    std::complex<double> a(1.0, -2.0);
    std::complex<double> b = -a;
    assert(b.real() == -1.0);
    assert(b.imag() == 2.0);
    return 0;
}
