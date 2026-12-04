#include <cassert>

template <class T> void f(T) { }
template <class T> void f(T*) { }

int main() {
    int x = 0;
    int* p = &x;
    f(p);
    assert(true);
    return 0;
}
