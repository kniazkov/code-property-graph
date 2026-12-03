#include <cassert>

int f(int, ...) { return 1; }

int main() {
    assert(f(1, "x", 2.0) == 1);
    return 0;
}
