#include <cassert>

int f(int x) { return x; }

int main() {
    int (*p)(int) = &f;
    assert((*p)(3) == 3);
    return 0;
}
