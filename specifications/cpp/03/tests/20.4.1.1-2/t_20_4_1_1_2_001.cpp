#include <cassert>
#include <memory>

int main() {
    std::allocator<int> a;
    const int x = 5;
    const int* p = a.address(x);
    assert(p == &x);
    return 0;
}
