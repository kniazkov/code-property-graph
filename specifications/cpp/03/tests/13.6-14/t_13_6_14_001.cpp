#include <cassert>
#include <cstddef>

int main() {
    int a[4] = {0, 0, 0, 0};
    int* p = a;
    int* q = a + 3;
    std::ptrdiff_t d = q - p;
    assert(d == 3);
    return 0;
}
