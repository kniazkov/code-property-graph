#include <cassert>
#include <memory>

int main() {
    std::allocator<int> a;
    int* p = a.allocate(2, 0);
    assert(p != 0);
    a.deallocate(p, 2);
    return 0;
}
