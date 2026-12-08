#include <cassert>
#include <complex>

int main() {
    std::complex<double> c(3.0, 4.0);
    assert(std::abs(c) == 5.0);
    return 0;
}
