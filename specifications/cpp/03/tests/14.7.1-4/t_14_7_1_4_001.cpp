#include <cassert>

template <class T> class B { };
template <class T> class D : public B<T> { };

int main() {
    D<int>* p = new D<int>;
    B<int>* q = p;
    delete p;
    assert(q != 0);
    return 0;
}
