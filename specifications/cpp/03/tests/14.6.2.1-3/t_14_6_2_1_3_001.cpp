#include <cassert>

template <class T1, class T2, int I> struct B {
    typedef T1 my_T1;
    static const int my_I = I;
    B<my_T1, T2, my_I>* b3;
};

int main() {
    B<int, char, 3> b;
    b.b3 = 0;
    assert(b.b3 == 0);
    return 0;
}
