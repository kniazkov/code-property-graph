#include <cassert>
#include <memory>

struct B {};
struct D : B {};

int main() {
    std::auto_ptr<D> d(new D);
    std::auto_ptr<B> b = static_cast<std::auto_ptr<B> >(d);
    assert(d.get() == 0);
    assert(b.get() != 0);
    return 0;
}
