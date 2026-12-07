#include <cassert>
#include <memory>

struct X {
    static int alive;
    X() { ++alive; }
    X(const X&) { ++alive; }
    ~X() { --alive; }
};

int X::alive = 0;

int main() {
    std::allocator<X> a;
    X* p = a.allocate(1);
    X v;
    a.construct(p, v);
    assert(X::alive == 2);
    a.destroy(p);
    assert(X::alive == 1);
    a.deallocate(p, 1);
    return 0;
}
