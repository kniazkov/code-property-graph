#include <cassert>
#include <cstdlib>

int cmp(const void* a, const void* b) {
    int x = *static_cast<const int*>(a);
    int y = *static_cast<const int*>(b);
    return (x > y) - (x < y);
}

int main() {
    int a[4] = {4, 2, 3, 1};
    std::qsort(a, 4, sizeof(int), cmp);
    assert(a[0] == 1);
    assert(a[3] == 4);
    return 0;
}
