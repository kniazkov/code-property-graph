#include <cassert>

void f() {
    class Y;
    class A {
        friend class Y;
    };
    Y* p = 0;
    assert(p == 0);
}

int main() {
    f();
    return 0;
}
