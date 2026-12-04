#include <cassert>

template <class T = int> class X { public: T v; };

int main() {
    X<> x;
    x.v = 1;
    assert(x.v == 1);
    return 0;
}
