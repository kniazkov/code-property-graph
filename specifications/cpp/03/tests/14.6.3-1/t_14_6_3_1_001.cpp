#include <cassert>

void g(double) { }
template <class T> struct Z { void f() { g(1); } };
void g(int) { }

int main() {
    Z<int> z;
    z.f();
    assert(true);
    return 0;
}
