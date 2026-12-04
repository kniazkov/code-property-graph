#include <cassert>

template <class T> T a(T x) { return x; }
template <typename U> U b(U x) { return x; }

int main() {
    assert(a(1) == 1);
    assert(b(2) == 2);
    return 0;
}
