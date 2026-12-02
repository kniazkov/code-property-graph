#include <cassert>

struct X {
    int value;
};

int main() {
    int X::* p = &X::value;
    int X::* const* q = &p;
    X x;
    x.value = 3;
    assert(x.**q == 3);
    return 0;
}
