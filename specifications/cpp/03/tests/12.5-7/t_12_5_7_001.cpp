#include <cassert>
#include <cstddef>

int freed = 0;
struct B {
    virtual ~B() {}
    static void operator delete(void* p) { ::operator delete(p); }
};
struct D : B {
    static void operator delete(void* p) { ++freed; ::operator delete(p); }
};

int main() {
    B* bp = new D;
    delete bp;
    assert(freed == 1);
    return 0;
}
