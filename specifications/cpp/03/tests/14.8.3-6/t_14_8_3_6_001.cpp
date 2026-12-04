#include <cassert>

template <class T> void f(T) { }

int main() {
    f("x");
    assert(true);
    return 0;
}
