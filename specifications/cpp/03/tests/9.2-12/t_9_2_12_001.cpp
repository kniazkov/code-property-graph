#include <cassert>

struct A { int a; int b; };

int main() {
    A x;
    assert(&x.a < &x.b);
    return 0;
}
