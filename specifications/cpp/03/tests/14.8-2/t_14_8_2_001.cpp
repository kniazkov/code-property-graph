#include <cassert>

template <class T> void f(T*) { static T s = 0; (void)s; }

int main() {
    int a = 0;
    char* b = 0;
    f(&a);
    f(&b);
    assert(true);
    return 0;
}
