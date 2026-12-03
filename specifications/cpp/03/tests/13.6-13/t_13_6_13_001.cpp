#include <cassert>

int main() {
    int a[3] = {1, 2, 3};
    int* p = a;
    assert(p[1] == 2);
    assert(*(p + 2) == 3);
    assert((p + 2) - p == 2);
    return 0;
}
