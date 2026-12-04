#include <cassert>

template <class T> void f(T) { }

int main() {
    f(1);
    assert(true);
    return 0;
}
