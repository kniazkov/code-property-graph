#include <cassert>

union U { int i; char c; };

int main() {
    U u;
    u.i = 3;
    assert(u.i == 3);
    assert(sizeof(U) >= sizeof(int));
    return 0;
}
