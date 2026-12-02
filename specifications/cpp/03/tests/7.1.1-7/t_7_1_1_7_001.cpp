#include <cassert>

static int f();
static int f() { return 1; }

int main() {
    assert(f() == 1);
    return 0;
}
