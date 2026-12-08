#include <cassert>
#include <complex>

int main() {
    std::complex<double> a(1.0, 2.0);
    a *= std::complex<double>(3.0, 4.0);
    assert(a.real() == -5.0);
    assert(a.imag() == 10.0);
    return 0;
}
