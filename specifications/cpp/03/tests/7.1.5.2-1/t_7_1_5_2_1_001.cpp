#include <cassert>

int main() {
    unsigned u = 3;
    signed s = -1;
    long l = 4;
    long double d = 1.5;
    assert(u == 3);
    assert(s == -1);
    assert(l == 4);
    assert(d == 1.5);
    return 0;
}
