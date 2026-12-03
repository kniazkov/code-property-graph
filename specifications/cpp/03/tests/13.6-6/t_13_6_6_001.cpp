#include <cassert>

int main() {
    int x = 4;
    int* p = &x;
    assert(*p == 4);
    *p = 5;
    assert(x == 5);
    return 0;
}
