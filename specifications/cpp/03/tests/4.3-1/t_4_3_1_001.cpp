#include <cassert>

int f() { return 7; }

int main() {
    int (*p)() = f;
    assert(p == &f);
    assert(p() == 7);
    return 0;
}
