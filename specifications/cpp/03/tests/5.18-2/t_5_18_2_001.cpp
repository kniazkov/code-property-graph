#include <cassert>

int f(int a, int b, int c) { return a + b + c; }

int main() {
    int t = 0;
    int r = f(1, (t = 3, t + 2), 4);
    assert(r == 10 && t == 3);
    return 0;
}
