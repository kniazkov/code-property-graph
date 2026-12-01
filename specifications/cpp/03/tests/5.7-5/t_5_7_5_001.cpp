#include <cassert>

int main() {
    int a[5] = {0, 1, 2, 3, 4};
    int* p = &a[1];

    assert(p + 3 == &a[4]);
    assert(p - 1 == &a[0]);
    assert(&a[4] + 1 == a + 5);
    assert((a + 5) - 1 == &a[4]);
    assert(p + 4 == a + 5);

    int* q = p + 3;
    assert(q == &a[4]);

    return 0;
}
