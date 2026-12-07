#include <cassert>
#include <memory>

struct B {};
struct D : B {};

int main() {
    std::auto_ptr<D> d(new D);
    std::auto_ptr<B> b(new B);
    std::auto_ptr<B>& r = (b = d);
    assert(&r == &b);
    return 0;
}
