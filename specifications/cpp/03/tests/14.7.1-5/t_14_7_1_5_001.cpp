#include <cassert>

template <class T> struct S { operator int() { return 1; } };
void f(int) { }
void f(S<int>&) { }

int main() {
    S<int> sr;
    f(sr);
    assert(true);
    return 0;
}
