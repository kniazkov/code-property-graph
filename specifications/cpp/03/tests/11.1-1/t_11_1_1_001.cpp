#include <cassert>

class X {
    int a;
public:
    int b;
protected:
    int c;
public:
    X() : a(1), b(2), c(3) {}
    int total() { return a + b + c; }
};

int main() {
    X x;
    assert(x.b == 2);
    assert(x.total() == 6);
    return 0;
}
