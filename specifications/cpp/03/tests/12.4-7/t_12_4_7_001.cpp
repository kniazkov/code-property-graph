#include <cassert>

int count = 0;
struct B {
    virtual ~B() { ++count; }
};
struct D : B {
    ~D() { ++count; }
};

int main() {
    B* p = new D;
    delete p;
    assert(count == 2);
    return 0;
}
