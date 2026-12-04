#include <cassert>

template <class T1> class A {
public:
    template <class T2> class B {
    public:
        template <class T3> void mf1(T3) { }
        void mf2() { }
    };
};

template <> template <class X> class A<int>::B {
public:
    template <class T> void mf1(T) { }
};

template <> template <> template <class T>
void A<int>::B<double>::mf1(T t) { (void)t; }

int main() {
    A<int>::B<double> b;
    b.mf1(1);
    assert(true);
    return 0;
}
