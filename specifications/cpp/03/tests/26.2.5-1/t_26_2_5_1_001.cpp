#include <cassert>
#include <complex>

int main() {
    std::complex<double> c(1.0, 2.0);
    c += 3.0;
    assert(c.real() == 4.0);
    assert(c.imag() == 2.0);
    return 0;
}
