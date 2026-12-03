#include <cassert>

struct S {
    template <typename T> operator T() const { return T(); }
};
int f(int x) { return x; }

int main() {
    S s;
    assert(f(s) == 0);
    return 0;
}
