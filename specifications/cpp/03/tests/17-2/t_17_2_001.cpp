#include <cassert>
#include <string>
#include <vector>
#include <algorithm>
#include <iostream>
#include <complex>
#include <stdexcept>

int main() {
    std::string s("abc");
    std::vector<int> v(3, 1);
    std::sort(v.begin(), v.end());
    std::complex<double> c(1.0, 2.0);
    std::runtime_error e("x");
    assert(s.size() == 3);
    assert(v[0] == 1);
    assert(c.real() == 1.0);
    (void)e;
    return 0;
}
