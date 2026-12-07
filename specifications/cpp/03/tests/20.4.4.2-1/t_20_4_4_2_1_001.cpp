#include <cassert>
#include <memory>

int main() {
    std::allocator<int> a;
    int* dst = a.allocate(3);
    std::uninitialized_fill(dst, dst + 3, 7);
    assert(dst[0] == 7);
    assert(dst[1] == 7);
    assert(dst[2] == 7);
    a.destroy(dst);
    a.destroy(dst + 1);
    a.destroy(dst + 2);
    a.deallocate(dst, 3);
    return 0;
}
