#include <cassert>

int f(int x) { return x; }
int f(double x) { return (int)x + 1; }

int main() {
    int (*p)(int) = &f;
    assert(p(2) == 2);
    return 0;
}
