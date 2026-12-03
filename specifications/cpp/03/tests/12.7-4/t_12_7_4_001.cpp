#include <cassert>
#include <typeinfo>

struct B { virtual ~B() {} };
struct D : B {
    bool same;
    D() : same(typeid(*this) == typeid(D)) {}
};

int main() {
    D d;
    assert(d.same);
    return 0;
}
