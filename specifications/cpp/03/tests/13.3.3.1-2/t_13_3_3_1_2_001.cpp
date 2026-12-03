#include <cassert>

int f(int x) { return x; }

int main() {
    const int a = 3;
    assert(f(a) == 3);
    return 0;
}
