#include <cassert>
#include <cmath>
#include <valarray>

int main() {
    std::valarray<double> a(2);
    a[0] = 0.0;
    a[1] = 1.0;
    std::valarray<double> b = std::exp(a);
    assert(std::abs(b[0] - 1.0) < 1e-9);
    return 0;
}
