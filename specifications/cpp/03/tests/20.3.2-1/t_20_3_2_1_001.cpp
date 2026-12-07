#include <cassert>
#include <functional>

int main() {
    std::plus<int> p;
    std::minus<int> m;
    std::multiplies<int> mu;
    std::divides<int> d;
    std::modulus<int> mo;
    std::negate<int> n;
    assert(p(1, 2) == 3);
    assert(m(5, 2) == 3);
    assert(mu(3, 4) == 12);
    assert(d(8, 2) == 4);
    assert(mo(7, 4) == 3);
    assert(n(5) == -5);
    return 0;
}
