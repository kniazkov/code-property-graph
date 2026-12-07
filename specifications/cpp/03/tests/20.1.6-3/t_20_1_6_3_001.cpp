#include <cassert>
#include <memory>

int main() {
    typedef std::allocator<int>::rebind<double>::other DoubleAlloc;
    DoubleAlloc a;
    DoubleAlloc::pointer p = a.allocate(1);
    a.deallocate(p, 1);
    assert(true);
    return 0;
}
