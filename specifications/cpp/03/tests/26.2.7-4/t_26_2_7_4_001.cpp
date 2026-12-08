#include <cassert>
#include <complex>

int main() {
    std::complex<double> c(0.0, 1.0);
    assert(std::arg(c) > 1.57);
    assert(std::arg(c) < 1.58);
    return 0;
}
