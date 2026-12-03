#include <cassert>

class B { public: int v; };
class D : public B { };

int main() {
    D d;
    d.v = 3;
    assert(d.v == 3);
    return 0;
}
