#include <cassert>
#include <complex>

int main() {
    std::complex<double> c(5.0, 2.0);
    std::complex<double>& r = (c -= 3.0);
    assert(r.real() == 2.0);
    return 0;
}
