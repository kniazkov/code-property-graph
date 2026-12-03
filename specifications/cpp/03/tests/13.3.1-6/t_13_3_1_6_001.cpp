#include <cassert>

struct T {
    int v;
    T() : v(0) {}
};
struct C : T {
    C(int) {}
};

int main() {
    T a;
    assert(a.v == 0);
    return 0;
}
