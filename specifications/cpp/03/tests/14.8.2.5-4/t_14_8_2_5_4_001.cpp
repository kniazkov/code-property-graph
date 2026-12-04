#include <cassert>

template <class T> void f(T, typename T::type) { }

struct S { typedef int type; };

int main() {
    S s;
    f(s, 1);
    assert(true);
    return 0;
}
