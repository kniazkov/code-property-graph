#include <cassert>
#include <complex>

int main() {
    std::complex<float> f(1.0f, 2.0f);
    assert(f.real() == 1.0f);
    return 0;
}
