#include <cassert>

class B {
protected:
    int p;
public:
    int q;
    B() : p(1), q(2) {}
};
class D1 : public B {
public:
    int getP() { return p; }
};
class D3 : private B {
public:
    int getQ() { return q; }
};

int main() {
    D1 a;
    D3 c;
    assert(a.getP() == 1);
    assert(a.q == 2);
    assert(c.getQ() == 2);
    return 0;
}
