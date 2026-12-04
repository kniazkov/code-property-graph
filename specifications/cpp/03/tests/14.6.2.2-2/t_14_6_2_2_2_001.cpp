#include <cassert>

template <class T> struct A {
    int v;
    void f() { this->v = 1; }
};

int main() {
    A<int> a;
    a.f();
    assert(a.v == 1);
    return 0;
}
