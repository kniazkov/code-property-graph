#include <cassert>

struct X {
    int value;
};

int main() {
    int X::* p = &X::value;
    int X::* const* q = &p;
    X x;
    x.value = 2;
    assert(x.**q == 2);
    return 0;
}
