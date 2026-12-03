#include <cassert>

class X {
public:
    int a;
private:
    int b;
public:
    int c;
    X() : a(1), b(2), c(3) {}
    int sum() { return a + b + c; }
};

int main() {
    X x;
    assert(x.sum() == 6);
    assert(&x.a != &x.c);
    return 0;
}
