#include <cassert>

int f(int x) { return x + 1; }

int main() {
    assert(f(1) == 2);
    return 0;
}
