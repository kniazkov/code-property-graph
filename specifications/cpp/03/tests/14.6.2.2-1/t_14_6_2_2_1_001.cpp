#include <cassert>

template <class T> void f(T t) { T x = t; (void)x; }

int main() {
    f(1);
    assert(true);
    return 0;
}
