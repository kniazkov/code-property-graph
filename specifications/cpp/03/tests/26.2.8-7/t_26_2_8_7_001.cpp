#include <cassert>
#include <cmath>
#include <complex>

int main() {
    std::complex<double> c(10.0, 0.0);
    std::complex<double> r = std::log10(c);
    assert(std::abs(r.real() - 1.0) < 1e-9);
    return 0;
}
