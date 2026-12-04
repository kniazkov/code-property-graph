#include <cassert>

template <class T> void f(T) { }

class A {
    friend void f<int>(int);
};

int main() {
    A a;
    f(1);
    assert(true);
    return 0;
}
