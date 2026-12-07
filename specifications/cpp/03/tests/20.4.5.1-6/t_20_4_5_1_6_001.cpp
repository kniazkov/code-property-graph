#include <cassert>
#include <memory>

struct B {};
struct D : B {};

int main() {
    std::auto_ptr<D> d(new D);
    std::auto_ptr<B> b(d);
    assert(b.get() != 0);
    return 0;
}
