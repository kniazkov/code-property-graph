#include <cassert>
#include <complex>
#include <sstream>

int main() {
    std::istringstream is("(3,4)");
    std::complex<double> c;
    is >> c;
    assert(!is.fail());
    assert(c.real() == 3.0);
    return 0;
}
