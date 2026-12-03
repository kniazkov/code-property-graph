#include <cassert>

class B { public: int m; };
class S : private B {
    friend class N;
};
class N : private S {
public:
    int f() {
        B* p = this;
        p->m = 5;
        return p->m;
    }
};

int main() {
    N n;
    assert(n.f() == 5);
    return 0;
}
