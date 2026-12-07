#include <cassert>
#include <memory>

int main() {
    int src[3];
    src[0] = 1;
    src[1] = 2;
    src[2] = 3;
    std::allocator<int> a;
    int* dst = a.allocate(3);
    std::uninitialized_copy(src, src + 3, dst);
    assert(dst[0] == 1);
    assert(dst[1] == 2);
    assert(dst[2] == 3);
    a.destroy(dst);
    a.destroy(dst + 1);
    a.destroy(dst + 2);
    a.deallocate(dst, 3);
    return 0;
}
