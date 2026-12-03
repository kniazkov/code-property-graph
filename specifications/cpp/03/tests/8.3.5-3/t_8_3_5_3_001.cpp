#include <cassert>

int f(int a[3]) { return a[0]; }

int main() {
    int a[2] = {5, 6};
    assert(f(a) == 5);
    return 0;
}
