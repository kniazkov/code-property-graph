#include <cassert>

template <class T> struct A {
    void f(int) { }
    template <class T2> void f(T2) { }
};

int main() {
    A<char> ac;
    ac.f(1);
    ac.f('c');
    ac.f<>(1);
    assert(true);
    return 0;
}
