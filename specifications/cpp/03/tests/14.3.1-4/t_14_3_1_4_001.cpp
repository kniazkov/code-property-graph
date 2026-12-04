#include <cassert>

template <class T> struct X { int f(const T&) { return 1; } };

int main() {
    X<int&> x;
    int i = 0;
    assert(x.f(i) == 1);
    return 0;
}
