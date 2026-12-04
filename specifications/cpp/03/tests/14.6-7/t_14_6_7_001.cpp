#include <cassert>

template <class T> struct A {
    void f(T t) { t = t; }
};

int main() {
    A<int> a;
    a.f(1);
    assert(true);
    return 0;
}
