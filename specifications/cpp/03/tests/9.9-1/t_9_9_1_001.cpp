#include <cassert>

class X {
public:
    typedef int I;
    class Y { public: int v; };
};

int main() {
    X::I e = 3;
    X::Y d;
    d.v = 2;
    assert(e == 3);
    assert(d.v == 2);
    return 0;
}
