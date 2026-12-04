#include <cassert>
#include <cstddef>

struct S { int a; int b; };

int main() {
    assert(offsetof(S, b) > 0);
    return 0;
}
