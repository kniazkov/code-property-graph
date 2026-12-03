#include <cassert>

int g = 5;
int f(int x = g) { return x; }

int main() {
    assert(f() == 5);
    return 0;
}
