#include <cassert>

template <class T1, class T2, int I> struct B {
    B<T1, T2, I>* b1;
};

int main() {
    B<int, char, 3> b;
    b.b1 = 0;
    assert(b.b1 == 0);
    return 0;
}
