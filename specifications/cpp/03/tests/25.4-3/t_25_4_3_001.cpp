#include <cassert>
#include <cstdlib>

int cmp(const void* a, const void* b) {
    int x = *static_cast<const int*>(a);
    int y = *static_cast<const int*>(b);
    return (x > y) - (x < y);
}

int main() {
    int a[3] = {1, 2, 3};
    int key = 3;
    int* p = static_cast<int*>(std::bsearch(&key, a, 3, sizeof(int), cmp));
    assert(p != 0);
    assert(*p == 3);
    return 0;
}
