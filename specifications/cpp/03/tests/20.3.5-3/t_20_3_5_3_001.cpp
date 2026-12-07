#include <cassert>
#include <functional>

int main() {
    std::unary_negate<std::binder2nd<std::less<int> > > n =
        std::not1(std::bind2nd(std::less<int>(), 5));
    assert(n(7));
    return 0;
}
