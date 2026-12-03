#include <cassert>

struct X {
    int v;
    X(int x) : v(x) {}
    operator bool() const { return v != 0; }
};

int main() {
    X a(0);
    X b(2);
    int i = a ? 1 : 0;
    int j = b ? 1 : 0;
    assert(i == 0);
    assert(j == 1);
    return 0;
}
