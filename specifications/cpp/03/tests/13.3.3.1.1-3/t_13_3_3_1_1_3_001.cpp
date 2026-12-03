#include <cassert>

int f(int) { return 1; }
int f(double) { return 2; }

int main() {
    assert(f(1) == 1);
    assert(f(1.5) == 2);
    return 0;
}
