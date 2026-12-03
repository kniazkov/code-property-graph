#include <cassert>

struct B { virtual ~B() {} };
struct D : B {
    bool ok;
    D() : ok(dynamic_cast<D*>(this) != 0) {}
};

int main() {
    D d;
    assert(d.ok);
    return 0;
}
