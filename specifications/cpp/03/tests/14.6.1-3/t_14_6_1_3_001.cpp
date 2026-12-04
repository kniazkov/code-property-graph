#include <cassert>

template <class T, T* p, class U = T> class X { public: U v; };
int g;

int main() {
    X<int, &g> x;
    x.v = 1;
    assert(x.v == 1);
    return 0;
}
