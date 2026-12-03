#include <cassert>

struct S { };
struct A { S s; int i; };

int main() {
    A a = { { }, 3 };
    assert(a.i == 3);
    return 0;
}
