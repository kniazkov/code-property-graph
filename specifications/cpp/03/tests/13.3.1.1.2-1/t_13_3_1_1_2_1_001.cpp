#include <cassert>

struct F { int operator()(int x) const { return x + 1; } };

int main() {
    F f;
    assert(f(2) == 3);
    return 0;
}
