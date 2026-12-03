#include <cassert>

struct X {
    int v;
    X(int x) : v(x) {}
    X(const char*, int = 0) : v(2) {}
};

int main() {
    X a = 1;
    X b = "text";
    assert(a.v == 1);
    assert(b.v == 2);
    return 0;
}
