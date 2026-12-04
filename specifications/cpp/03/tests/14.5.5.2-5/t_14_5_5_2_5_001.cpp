#include <cassert>

template <class T> void f(T) { }
template <class T> void f(T*, int = 1) { }

int main() {
    int* ip = 0;
    f(ip);
    assert(true);
    return 0;
}
