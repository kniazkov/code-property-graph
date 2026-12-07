#include <cassert>
#include <memory>

int main() {
    int src[2];
    src[0] = 1;
    src[1] = 2;
    std::allocator<int> a;
    int* dst = a.allocate(2);
    int* end = std::uninitialized_copy(src, src + 2, dst);
    assert(end == dst + 2);
    a.destroy(dst);
    a.destroy(dst + 1);
    a.deallocate(dst, 2);
    return 0;
}
