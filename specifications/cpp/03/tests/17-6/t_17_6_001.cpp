#include <cassert>
#include <complex>
#include <valarray>

int main() {
    std::complex<double> c(3.0, 4.0);
    std::valarray<int> v(2);
    v[0] = 1;
    v[1] = 2;
    assert(c.real() == 3.0);
    assert(v.sum() == 3);
    return 0;
}
