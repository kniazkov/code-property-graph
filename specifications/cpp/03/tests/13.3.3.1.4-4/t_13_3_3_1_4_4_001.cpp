#include <cassert>

int f(int& x) { return x; }

int main() {
    int a = 2;
    assert(f(a) == 2);
    return 0;
}
