#include <cassert>
#include <memory>

struct X {};

int main() {
    X* raw = new X;
    std::auto_ptr<X> p;
    p.reset(raw);
    assert(p.get() == raw);
    return 0;
}
