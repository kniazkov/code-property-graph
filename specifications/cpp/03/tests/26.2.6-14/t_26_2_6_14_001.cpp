#include <cassert>
#include <complex>
#include <sstream>

int main() {
    std::istringstream is("(5,6)");
    std::complex<double> c;
    std::istream& r = (is >> c);
    assert(&r == &is);
    return 0;
}
