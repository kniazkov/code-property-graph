#include <cassert>

int twice(int x) { return x * 2; }

int main() {
    int (*p)(int) = twice;
    int (*q)(int) = twice;
    p = q;
    assert(p(2) == 4);
    return 0;
}
