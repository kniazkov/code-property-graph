#include <cassert>
#include <memory>

int main() {
    std::allocator<int> a;
    int* p = a.allocate(1);
    a.deallocate(p, 1);
    assert(true);
    return 0;
}
