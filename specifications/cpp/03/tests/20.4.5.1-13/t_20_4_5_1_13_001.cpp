#include <cassert>
#include <memory>

struct X {
    static int alive;
    X() { ++alive; }
    ~X() { --alive; }
};

int X::alive = 0;

int main() {
    {
        std::auto_ptr<X> p(new X);
        assert(X::alive == 1);
    }
    assert(X::alive == 0);
    return 0;
}
