#include <cassert>

int f(int = 0) { return 1; }

int main() {
    int (*p)(int) = &f;
    assert(p(5) == 1);
    return 0;
}
