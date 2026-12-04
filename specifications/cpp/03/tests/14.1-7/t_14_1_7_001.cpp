#include <cassert>

template <double* pd> struct Y { int v; };
double d;
int main() {
    Y<&d> y;
    y.v = 1;
    assert(y.v == 1);
    return 0;
}
