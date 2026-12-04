#include <cassert>

template <class T> class A {
    static const int i = 5;
    int n1[i];
    int n2[A::i];
    int n3[A<T>::i];
public:
    int f();
};

template <class T> int A<T>::f() { return i; }

int main() {
    A<int> a;
    assert(a.f() == 5);
    return 0;
}
