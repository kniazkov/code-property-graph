#include <cassert>

struct S {
    int v;
    S() : v(6) {}
    operator int&() { return v; }
};

int main() {
    S s;
    int& r = s;
    assert(r == 6);
    return 0;
}
