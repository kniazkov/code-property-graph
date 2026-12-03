#include <cassert>

struct A { int x; int y; };
struct B { int p; int q; };

int main() {
    assert(sizeof(A) == sizeof(B));
    return 0;
}
