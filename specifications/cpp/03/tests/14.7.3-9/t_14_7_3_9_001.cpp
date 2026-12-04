#include <cassert>

namespace N {
    template <class T> class X { };
    template <> class X<int> { public: int v; };
}

int main() {
    N::X<int> x;
    x.v = 1;
    assert(x.v == 1);
    return 0;
}
