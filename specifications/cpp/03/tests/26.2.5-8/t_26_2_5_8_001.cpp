#include <cassert>
#include <complex>

int main() {
    std::complex<double> c(4.0, 6.0);
    std::complex<double>& r = (c /= 2.0);
    assert(r.real() == 2.0);
    return 0;
}
