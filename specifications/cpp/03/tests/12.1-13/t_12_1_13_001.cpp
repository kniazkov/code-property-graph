#include <cassert>

struct C {
    int v;
    C(int x) : v(x) {}
};

int main() {
    int n = C(5).v;
    assert(n == 5);
    return 0;
}
