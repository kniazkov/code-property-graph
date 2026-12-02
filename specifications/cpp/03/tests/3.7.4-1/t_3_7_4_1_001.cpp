#include <cassert>

struct Base {
    int b;
};

struct Derived : Base {
    int m;
};

int main() {
    Derived d;
    d.b = 1;
    d.m = 2;
    assert(d.b == 1 && d.m == 2);
    return 0;
}
