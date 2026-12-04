#include <cassert>

template <class T> void f(T&) { }
template <class T> void f(T*) { }

int main() {
    int* p = 0;
    f(p);
    assert(true);
    return 0;
}
