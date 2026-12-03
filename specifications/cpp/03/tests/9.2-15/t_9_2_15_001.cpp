#include <cassert>

union A { int x; char y; };
union B { int p; char q; };

int main() {
    assert(sizeof(A) == sizeof(B));
    return 0;
}
