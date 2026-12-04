#include <cassert>

struct B { int m; };
template <class T> void f(T& t) { t.m = 1; }

int main() {
    B b;
    f(b);
    assert(b.m == 1);
    return 0;
}
