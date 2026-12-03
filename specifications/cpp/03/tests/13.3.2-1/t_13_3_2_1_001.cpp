#include <cassert>

int f(int) { return 1; }

int main() {
    assert(f(1) == 1);
    return 0;
}
