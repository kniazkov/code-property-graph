#include <cassert>

struct A { int& r; };

int main() {
    int i = 4;
    A a = { i };
    assert(a.r == 4);
    return 0;
}
