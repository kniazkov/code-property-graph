#include <cassert>

int f(int) { return 1; }
int f(int, int) { return 2; }

int main() {
    assert(f(1) == 1);
    assert(f(1, 2) == 2);
    return 0;
}
