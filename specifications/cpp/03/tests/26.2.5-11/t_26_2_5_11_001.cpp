#include <cassert>
#include <complex>

int main() {
    std::complex<double> a(5.0, 6.0);
    a -= std::complex<double>(1.0, 2.0);
    assert(a.real() == 4.0);
    assert(a.imag() == 4.0);
    return 0;
}
