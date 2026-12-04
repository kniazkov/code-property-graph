#include <cassert>

template <class T> T f(T x, T y = T(1)) { return x + y; }

int main() {
    assert(f(2) == 3);
    return 0;
}
