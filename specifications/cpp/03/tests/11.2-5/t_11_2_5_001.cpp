#include <cassert>

class B;
class A {
    int i;
    friend void f(B*);
public:
    A() : i(0) {}
    int get() const { return i; }
};
class B : public A { };
void f(B* p) { p->i = 7; }

int main() {
    B b;
    f(&b);
    assert(b.get() == 7);
    return 0;
}
