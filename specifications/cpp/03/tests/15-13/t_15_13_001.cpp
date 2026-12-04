#include <cassert>

struct C {
    int i;
    C(int x) try : i(x) { } catch (...) { assert(x == 5); }
};

int main() {
    C c(5);
    assert(c.i == 5);
    return 0;
}
