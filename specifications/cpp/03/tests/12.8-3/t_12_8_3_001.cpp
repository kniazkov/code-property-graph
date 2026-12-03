#include <cassert>

struct X {
    int v;
    X(int x) : v(x) {}
};

int main() {
    X a(1);
    X b = a;
    assert(b.v == 1);
    return 0;
}
