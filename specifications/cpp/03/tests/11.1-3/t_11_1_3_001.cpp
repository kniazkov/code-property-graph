#include <cassert>

class X {
public:
    class A { public: int v; };
    class A;
};

int main() {
    X::A a;
    a.v = 2;
    assert(a.v == 2);
    return 0;
}
