#include <cassert>

static union { int a; };

int main() {
    a = 2;
    assert(a == 2);
    return 0;
}
