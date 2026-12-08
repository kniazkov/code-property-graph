#include <cassert>
#include <complex>

int main() {
    std::complex<double> a(1.0, 2.0);
    std::complex<double> b(3.0, 4.0);
    a += b;
    assert(a.real() == 4.0);
    assert(a.imag() == 6.0);
    return 0;
}
