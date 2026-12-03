#include <cassert>

struct X {
    typedef int T;
    static T count;
    void f(T);
};

X::T X::count = 0;
void X::f(T t) { count = t; }

int main() {
    X x;
    x.f(7);
    assert(X::count == 7);
    return 0;
}
