#include <cassert>

template <class T = int> struct A { static int x; };
template <class U> void g(U) { }

template <> struct A<double> { };
template <> void g(char) { }

int main() {
    A<double> a;
    (void)a;
    g('c');
    assert(true);
    return 0;
}
