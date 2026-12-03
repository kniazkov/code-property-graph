#include <cassert>

struct X {
    int a;
    int b;
    X(int i) : a(i), b(this->a + 1) {}
};

int main() {
    X x(3);
    assert(x.a == 3);
    assert(x.b == 4);
    return 0;
}
