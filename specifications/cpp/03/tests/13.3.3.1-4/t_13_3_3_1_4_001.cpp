#include <cassert>

struct T {
    int v;
    T(int x) : v(x) {}
};
struct S {
    operator T() const { T t(2); return t; }
};

int main() {
    S s;
    T t = s;
    assert(t.v == 2);
    return 0;
}
