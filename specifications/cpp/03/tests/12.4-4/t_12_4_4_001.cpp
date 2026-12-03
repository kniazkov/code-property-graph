#include <cassert>

int count = 0;
struct A {
    ~A() { ++count; }
};

int main() {
    { A a; (void)a; }
    assert(count == 1);
    return 0;
}
