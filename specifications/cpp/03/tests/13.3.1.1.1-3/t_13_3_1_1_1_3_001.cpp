#include <cassert>

int f(int x) { return x; }

int main() {
    assert(f(4) == 4);
    return 0;
}
