#include <cassert>

template <class T1, class T2 = int> class A;
template <class T1 = int, class T2> class A { public: T1 a; T2 b; };

int main() {
    A<> x;
    x.a = 1;
    x.b = 2;
    assert(x.a == 1);
    assert(x.b == 2);
    return 0;
}
