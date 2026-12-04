#include <cassert>

template <class T1> class A {
public:
    template <class T2> class B {
    public:
        void mf() { }
    };
};

template <> template <> class A<int>::B<double> {
public:
    void mf() { }
};

int main() {
    A<int>::B<double> b;
    b.mf();
    assert(true);
    return 0;
}
