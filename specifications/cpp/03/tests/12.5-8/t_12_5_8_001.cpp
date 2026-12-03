#include <cassert>
#include <cstddef>

int freed = 0;
struct B {
    virtual ~B() {}
    void operator delete(void* p) { ++freed; ::operator delete(p); }
};
struct D : B { };

int main() {
    B* p = new D;
    delete p;
    assert(freed == 1);
    return 0;
}
