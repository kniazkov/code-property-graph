#include <cassert>

struct S {
    typedef struct A {} A;
    typedef struct B B;
};

int main() {
    S::A a;
    assert(sizeof(a) >= 1);
    return 0;
}
