#include <cassert>

class B { public: int v; };
class X : virtual public B { };
class Y : virtual public B { };
class Z : public B { };
class AA : public X, public Y, public Z { };

int main() {
    AA aa;
    aa.Z::v = 1;
    aa.X::v = 2;
    assert(aa.Z::v == 1);
    assert(aa.X::v == 2);
    return 0;
}
