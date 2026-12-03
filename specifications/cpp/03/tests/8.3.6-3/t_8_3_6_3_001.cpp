#include <cassert>

int f(int a = 2) { return a; }

int main() {
    assert(f() == 2);
    return 0;
}
