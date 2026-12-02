#include <cassert>

struct X {
    int value;
};

int main() {
    int X::* p = &X::value;
    int X::* const* q = &p;
    X x;
    x.value = 1;
    assert(x.**q == 1);
    return 0;
}
