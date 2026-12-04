#include <cassert>

template <class T> class X {
public:
    X* p;
    X<T>* p2;
    X<int>* p3;
};

int main() {
    X<int> x;
    x.p = 0;
    x.p2 = 0;
    x.p3 = 0;
    assert(x.p == 0);
    return 0;
}
