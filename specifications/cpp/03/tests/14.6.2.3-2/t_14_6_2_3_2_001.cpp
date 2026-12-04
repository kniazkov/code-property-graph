#include <cassert>

template <int N> struct A { static const int n = N; int a[n]; };

int main() {
    A<3> x;
    x.a[0] = 1;
    assert(x.a[0] == 1);
    return 0;
}
