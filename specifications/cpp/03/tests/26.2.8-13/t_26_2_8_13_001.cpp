#include <cassert>
#include <cmath>
#include <complex>

int main() {
    std::complex<double> c(4.0, 0.0);
    std::complex<double> r = std::sqrt(c);
    assert(std::abs(r.real() - 2.0) < 1e-9);
    return 0;
}
