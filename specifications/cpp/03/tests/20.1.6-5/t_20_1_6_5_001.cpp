#include <cassert>
#include <memory>

int main() {
    std::allocator<int> a;
    std::allocator<int> b;
    assert(a == b);
    int* p = a.allocate(1);
    a.deallocate(p, 1);
    return 0;
}
