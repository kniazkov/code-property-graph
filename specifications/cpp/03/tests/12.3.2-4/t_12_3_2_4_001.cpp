#include <cassert>

struct X {
    int v;
    operator int*() { return &v; }
};

int main() {
    X x;
    x.v = 3;
    int* p = x;
    assert(*p == 3);
    return 0;
}
