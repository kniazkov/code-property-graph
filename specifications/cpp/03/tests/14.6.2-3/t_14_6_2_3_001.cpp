#include <cassert>

typedef double A;
template <class T> class B { typedef int A; };
template <class T> struct X : B<T> {
    A a;
};

int main() {
    X<int> x;
    x.a = 1.5;
    assert(x.a == 1.5);
    return 0;
}
