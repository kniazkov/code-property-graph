#include <cassert>

int f(int, int);
int f(int, int = 7);
int f(int a, int b) { return a + b; }

int main() {
    assert(f(3) == 10);
    return 0;
}
