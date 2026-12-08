#include <cassert>
#include <complex>

int main() {
    std::complex<double> c(3.5, -1.5);
    assert(c.real() == 3.5);
    assert(c.imag() == -1.5);
    return 0;
}
