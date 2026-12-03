#include <cassert>

class A {
public:
    int f(int x = 2) { return x; }
};

int main() {
    A a;
    assert(a.f() == 2);
    return 0;
}
