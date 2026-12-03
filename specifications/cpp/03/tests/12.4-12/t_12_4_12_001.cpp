#include <cassert>
#include <new>

int count = 0;
struct A {
    ~A() { ++count; }
};

int main() {
    A* p = new A;
    p->~A();
    assert(count == 1);
    ::operator delete(p);
    return 0;
}
