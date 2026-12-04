#include <cassert>

template <class T> class A {
public:
    A* p1;
    A<T>* p2;
};

int main() {
    A<int> a;
    a.p1 = 0;
    a.p2 = 0;
    assert(a.p1 == 0);
    return 0;
}
