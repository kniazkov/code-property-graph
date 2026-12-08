#include <cassert>
#include <complex>

int main() {
    std::complex<double> a(1.0, 2.0);
    std::complex<double> b(1.0, 2.0);
    std::complex<double> c(1.0, 3.0);
    assert(a == b);
    assert(!(a == c));
    return 0;
}
