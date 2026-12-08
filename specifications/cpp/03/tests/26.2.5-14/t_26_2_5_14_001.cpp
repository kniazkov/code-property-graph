#include <cassert>
#include <complex>

int main() {
    std::complex<double> a(1.0, 2.0);
    std::complex<double>& r = (a *= std::complex<double>(3.0, 4.0));
    assert(r.real() == -5.0);
    return 0;
}
