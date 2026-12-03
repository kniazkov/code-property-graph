#include <cassert>

int main() {
    int a = 6;
    a &= 3;
    assert(a == 2);
    a <<= 2;
    assert(a == 8);
    return 0;
}
