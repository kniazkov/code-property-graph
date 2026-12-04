#include <cassert>

template <class T, class U = int> class X { public: U v; };

int main() {
    X<int> x;
    x.v = 1;
    assert(x.v == 1);
    return 0;
}
