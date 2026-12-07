#include <cassert>
#include <cstddef>
#include <memory>

int main() {
    std::allocator<int> a;
    std::allocator<int> b;
    assert(a == b);
    std::allocator<int>::pointer p = 0;
    std::allocator<int>::const_pointer cp = 0;
    std::allocator<int>::size_type n = 0;
    std::allocator<int>::difference_type d = 0;
    assert(p == cp);
    assert(n == 0);
    assert(d == 0);
    return 0;
}
