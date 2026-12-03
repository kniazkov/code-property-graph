#include <cassert>

int f(int x) { return x + 1; }
int a = 2;
int b = f(a);

int main() {
    assert(b == 3);
    return 0;
}
