#include <cassert>
#include <memory>

struct X {
    static int alive;
    X() { ++alive; }
    ~X() { --alive; }
};

int X::alive = 0;

int main() {
    std::auto_ptr<X> a(new X);
    std::auto_ptr<X> b(new X);
    assert(X::alive == 2);
    b = a;
    assert(X::alive == 1);
    assert(a.get() == 0);
    return 0;
}
