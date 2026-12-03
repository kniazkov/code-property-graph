#include <cassert>

struct A {
    int i;
    static int s;
    int j;
};

int A::s = 0;

int main() {
    A a = { 1, 2 };
    assert(a.i == 1);
    assert(a.j == 2);
    return 0;
}
