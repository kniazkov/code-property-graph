#include <cassert>

int main() {
    int a = 1, b = 2;
    int& r = a;
    r = b;
    assert(a == 2);
    assert(b == 2);
    return 0;
}
