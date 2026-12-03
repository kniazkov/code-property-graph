#include <cassert>

int count = 0;
struct A {
    ~A() { ++count; }
};
struct B { A a; };

int main() {
    { B b; (void)b; }
    assert(count == 1);
    return 0;
}
