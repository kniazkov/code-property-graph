#include <cassert>

namespace N { struct A { }; void f(A) { } }
template <class T> void g(T t) { f(t); }

int main() {
    N::A a;
    g(a);
    assert(true);
    return 0;
}
