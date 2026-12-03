#include <cassert>

struct T {
    int v;
    T(int x) : v(x) {}
};
struct S {
    operator T() const { T t(4); return t; }
};

int main() {
    S s;
    T t = s;
    assert(t.v == 4);
    return 0;
}
