#include <cassert>

typedef int F(int);
F f;
int f(int x) { return x + 1; }

int main() {
    assert(f(2) == 3);
    return 0;
}
