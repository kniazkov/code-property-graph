#include <cassert>

template <class T> void f(T x, T y = T(2), T z = T(3)) { (void)x; (void)y; (void)z; }

int main() {
    f(1);
    f(1, 2);
    assert(true);
    return 0;
}
