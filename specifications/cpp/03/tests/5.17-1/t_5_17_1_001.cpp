#include <cassert>

int main() {
    int a = 1, b = 2;
    int r = (a = b);
    assert(r == 2 && a == 2);
    (a = b) = 3;
    assert(a == 3);
    return 0;
}
