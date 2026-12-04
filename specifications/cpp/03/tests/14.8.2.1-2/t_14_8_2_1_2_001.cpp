#include <cassert>

template <class T> void f(T* p) { (void)p; }

int main() {
    int a[3];
    f(a);
    assert(true);
    return 0;
}
