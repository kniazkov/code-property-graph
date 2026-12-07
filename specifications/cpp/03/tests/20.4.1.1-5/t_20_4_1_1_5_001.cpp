#include <cassert>
#include <memory>

int main() {
    std::allocator<int> a;
    int* p = a.allocate(3);
    assert(p != 0);
    a.deallocate(p, 3);
    return 0;
}
