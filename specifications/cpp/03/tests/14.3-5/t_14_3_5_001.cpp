#include <cassert>

template <class T> struct A { ~A() {} };

int main() {
    A<int>* p = new A<int>;
    p->A<int>::~A();
    assert(true);
    return 0;
}
