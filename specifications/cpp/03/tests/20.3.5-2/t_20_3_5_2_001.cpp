#include <cassert>
#include <functional>

int main() {
    std::binder2nd<std::less<int> > p = std::bind2nd(std::less<int>(), 5);
    std::unary_negate<std::binder2nd<std::less<int> > > n(p);
    assert(n(7));
    return 0;
}
