#include <cassert>
#include <complex>
#include <valarray>

int main() {
    std::valarray<std::complex<double> > v(2);
    v[0] = std::complex<double>(1.0, 0.0);
    v[1] = std::complex<double>(2.0, 0.0);
    std::complex<double> s = v.sum();
    assert(s.real() == 3.0);
    return 0;
}
