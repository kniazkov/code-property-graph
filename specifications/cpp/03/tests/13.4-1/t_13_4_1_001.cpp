#include <cassert>

int f(int x) { return x; }
int (*p)(int) = &f;

int main() {
    assert(p(3) == 3);
    return 0;
}
