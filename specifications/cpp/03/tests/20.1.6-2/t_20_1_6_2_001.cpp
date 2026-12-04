#include <cassert>
#include <memory>

int main() {
    std::allocator<int> a;
    int* p = a.allocate(2);
    a.deallocate(p, 2);
    assert(true);
    return 0;
}
