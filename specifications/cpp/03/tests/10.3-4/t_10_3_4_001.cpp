#include <cassert>

int n = 0;
struct A { virtual ~A() { n++; } };
struct B : A { ~B() { n += 10; } };

int main() {
    A* p = new B;
    delete p;
    assert(n == 11);
    return 0;
}
