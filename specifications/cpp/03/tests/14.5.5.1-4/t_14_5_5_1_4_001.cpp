#include <cassert>

template <class T> void f() { }
template <int I> void f() { }

int main() {
    f<int>();
    assert(true);
    return 0;
}
