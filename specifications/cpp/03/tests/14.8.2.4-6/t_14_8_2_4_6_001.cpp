#include <cassert>

template <class T> void f(T&) { }
template <class T> void f(const T&) { }

int main() {
    int i = 0;
    f(i);
    assert(true);
    return 0;
}
