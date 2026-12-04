#include <cassert>

template <class T> void f(T, T) { }

int main() {
    f(1, 2);
    assert(true);
    return 0;
}
