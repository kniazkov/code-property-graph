#include <cassert>
#include <cmath>
#include <complex>

int main() {
    std::complex<double> c = std::polar(2.0, 0.0);
    assert(std::abs(c.real() - 2.0) < 1e-9);
    assert(std::abs(c.imag()) < 1e-9);
    return 0;
}
