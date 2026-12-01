#include <cassert>
#include <cstddef>

int main() {
    int a[3] = {10, 20, 30};
    int* p = &a[1];

    assert(p + 0 == p);
    assert(p - 0 == p);
    assert(p - p == std::ptrdiff_t(0));
    assert((a + 3) - (a + 3) == std::ptrdiff_t(0));

    int* null_pointer = 0;
    assert(null_pointer - null_pointer == std::ptrdiff_t(0));

    return 0;
}
