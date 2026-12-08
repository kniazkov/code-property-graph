#include <cassert>
#include <complex>

int main() {
    std::complex<double> c(1.5, 2.5);
    assert(std::imag(c) == 2.5);
    return 0;
}
