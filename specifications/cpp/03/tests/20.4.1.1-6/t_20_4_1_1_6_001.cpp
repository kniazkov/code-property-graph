#include <cassert>
#include <memory>

int main() {
    std::allocator<int> a;
    int* p = a.allocate(1);
    assert(p != 0);
    a.deallocate(p, 1);
    return 0;
}
