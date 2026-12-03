#include <cassert>
#include <new>

int count = 0;
struct A {
    ~A() { ++count; }
};

int main() {
    char buf[sizeof(A)];
    A* p = new (buf) A;
    p->~A();
    assert(count == 1);
    return 0;
}
