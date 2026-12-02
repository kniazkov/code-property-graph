#include <cassert>

int f() { return 7; }

int main() {
    int x = f();
    assert(x == 7);
    return 0;
}
