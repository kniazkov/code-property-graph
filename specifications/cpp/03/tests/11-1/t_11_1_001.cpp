#include <cassert>

class X {
    int a;
protected:
    int b;
public:
    int c;
    X() : a(1), b(2), c(3) {}
    int sum() { return a + b + c; }
};
struct Y : X {
    int get() { return b; }
};

int main() {
    Y y;
    assert(y.c == 3);
    assert(y.get() == 2);
    assert(y.sum() == 6);
    return 0;
}
