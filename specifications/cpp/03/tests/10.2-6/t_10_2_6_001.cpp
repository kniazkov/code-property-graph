#include <cassert>

class V { public: int x; };
class W { public: int y; };
class B : public virtual V, public W { public: int x; int y; };
class C : public virtual V, public W { };
class D : public B, public C { };

int main() {
    D d;
    d.x = 1;
    assert(d.x == 1);
    return 0;
}
