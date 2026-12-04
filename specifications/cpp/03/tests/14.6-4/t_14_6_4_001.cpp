#include <cassert>

struct B { typedef int type; };
template <class T> void f(T) { typename T::type x = 0; (void)x; }

int main() {
    f(B());
    assert(true);
    return 0;
}
