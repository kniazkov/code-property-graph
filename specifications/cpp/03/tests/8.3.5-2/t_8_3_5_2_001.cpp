#include <cassert>

int f() { return 1; }
int g(void) { return 2; }
int h(int a, ...) { return a; }

int main() {
    assert(f() == 1);
    assert(g() == 2);
    assert(h(3, 4, 5) == 3);
    return 0;
}
