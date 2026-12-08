#include <cassert>
#include <complex>

int main() {
    std::complex<double> c(7.0, -2.0);
    assert(c.real() == 7.0);
    assert(c.imag() == -2.0);
    return 0;
}
