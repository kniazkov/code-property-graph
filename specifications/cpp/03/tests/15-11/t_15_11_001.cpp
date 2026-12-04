#include <cassert>

struct C {
    int i;
    C(int x) try : i(x) { } catch (...) { }
};

int main() {
    C c(1);
    assert(c.i == 1);
    return 0;
}
