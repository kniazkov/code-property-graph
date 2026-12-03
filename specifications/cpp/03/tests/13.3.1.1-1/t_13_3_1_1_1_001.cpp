#include <cassert>

int f(int x) { return x; }

int main() {
    assert((f)(2) == 2);
    return 0;
}
