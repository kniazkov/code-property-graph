#include <cassert>

template <class T, int N> void f(T (&)[N]) { }

int main() {
    int a[3];
    f(a);
    assert(true);
    return 0;
}
