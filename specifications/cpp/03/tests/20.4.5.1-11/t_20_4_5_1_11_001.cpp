#include <cassert>
#include <memory>

struct B {};
struct D : B {};

int main() {
    std::auto_ptr<D> d(new D);
    std::auto_ptr<B> b(new B);
    b = d;
    assert(d.get() == 0);
    assert(b.get() != 0);
    return 0;
}
