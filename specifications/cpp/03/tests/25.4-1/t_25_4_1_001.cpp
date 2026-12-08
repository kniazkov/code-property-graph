#include <cassert>
#include <cstdlib>

int cmp(const void* a, const void* b) {
    int x = *static_cast<const int*>(a);
    int y = *static_cast<const int*>(b);
    return (x > y) - (x < y);
}

int main() {
    int a[3] = {3, 1, 2};
    std::qsort(a, 3, sizeof(int), cmp);
    assert(a[0] == 1);
    assert(a[2] == 3);
    return 0;
}
