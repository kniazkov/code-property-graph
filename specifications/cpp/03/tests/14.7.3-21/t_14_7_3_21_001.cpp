#include <cassert>

template <class T> void f(T) { }
template <> void f(int) { }

int main() {
    f(1);
    assert(true);
    return 0;
}
