#include <cassert>

template <class T> void f(const T*) { }

int main() {
    int* p = 0;
    f(p);
    assert(true);
    return 0;
}
