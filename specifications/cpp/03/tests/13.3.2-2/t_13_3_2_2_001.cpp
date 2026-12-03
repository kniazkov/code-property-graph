#include <cassert>

int f(int a, int b = 2) { return a + b; }
int g(int a, ...) { return a; }

int main() {
    assert(f(1) == 3);
    assert(g(4, 5, 6) == 4);
    return 0;
}
