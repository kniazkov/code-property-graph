#include <cassert>

int main() {
    int a[3] = {1, 2, 3};
    int* p = a;
    p += 2;
    assert(*p == 3);
    p -= 1;
    assert(*p == 2);
    return 0;
}
