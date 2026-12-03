#include <cassert>

struct A { int x; };

int main() {
    A a = { 5 };
    A b = a;
    assert(b.x == 5);
    return 0;
}
