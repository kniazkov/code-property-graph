#include <cassert>

int main() {
    int a[3] = {1, 2, 3};
    int* p = a;
    ++p;
    assert(*p == 2);
    p--;
    assert(*p == 1);
    return 0;
}
