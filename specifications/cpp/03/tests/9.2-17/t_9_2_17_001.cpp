#include <cassert>

struct A { int x; int y; };

int main() {
    A a;
    a.x = 5;
    int* p = reinterpret_cast<int*>(&a);
    assert(*p == 5);
    return 0;
}
