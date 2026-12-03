#include <cassert>

int count = 0;
struct A {
    ~A() { ++count; }
};

int main() {
    { A a; (void)a; }
    assert(count == 1);
    A* p = new A;
    delete p;
    assert(count == 2);
    return 0;
}
