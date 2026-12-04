#include <cassert>

template <class T> void f(T) { }
template <class T> inline T g(T) { return T(); }

template <> inline void f<>(int) { }
template <> int g<>(int) { return 0; }

int main() {
    f(1);
    assert(g(1) == 0);
    return 0;
}
