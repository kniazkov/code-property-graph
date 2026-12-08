#include <cassert>
#include <complex>

int main() {
    std::complex<double> c(3.0, 4.0);
    assert(std::norm(c) == 25.0);
    return 0;
}
