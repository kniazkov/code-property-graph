#include <cassert>
#include <limits>
#include <complex>

int main() {
    assert(std::numeric_limits<int>::is_specialized);
    assert(!std::numeric_limits<std::complex<double> >::is_specialized);
    return 0;
}
