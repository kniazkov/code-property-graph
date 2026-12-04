#include <cassert>

template <int* p> struct X { int v; };
int a[3];

int main() {
    X<a> x;
    x.v = 1;
    assert(x.v == 1);
    return 0;
}
