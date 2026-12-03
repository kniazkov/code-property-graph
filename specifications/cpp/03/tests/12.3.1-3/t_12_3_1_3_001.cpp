#include <cassert>

struct X {
    int v;
    X(int x) : v(x) {}
};

int main() {
    X a(2);
    X b = a;
    assert(b.v == 2);
    return 0;
}
