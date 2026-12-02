#include <cassert>

static int counter() {
    static int n = 0;
    return ++n;
}

int main() {
    assert(counter() == 1);
    assert(counter() == 2);
    return 0;
}
