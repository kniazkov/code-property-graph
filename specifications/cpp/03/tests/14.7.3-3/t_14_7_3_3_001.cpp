#include <cassert>

template <class T> class X;
template <> class X<char*> { public: int v; };

int main() {
    X<char*> x;
    x.v = 1;
    assert(x.v == 1);
    return 0;
}
