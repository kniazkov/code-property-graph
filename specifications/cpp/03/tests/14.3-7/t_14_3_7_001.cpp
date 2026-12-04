#include <cassert>

template <class T> T id(T x) { return x; }
template <class T, class U> T id(T x, U) { return x; }

int main() {
    assert(id(3) == 3);
    return 0;
}
