#include <cassert>

struct Base {
    int seen;
    Base() : seen(0) { hook(); }
    virtual void hook() { seen = 1; }
    virtual void pure() = 0;
};
struct Derived : Base {
    void pure() {}
};

int main() {
    Derived d;
    assert(d.seen == 1);
    return 0;
}
