#include <cassert>
#include <cmath>
#include <complex>

int main() {
    std::complex<double> x(2.0, 0.0);
    std::complex<double> r = std::pow(x, 2);
    assert(std::abs(r.real() - 4.0) < 1e-9);
    return 0;
}
