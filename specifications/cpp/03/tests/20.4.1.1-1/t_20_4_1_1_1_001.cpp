#include <cassert>
#include <memory>

int main() {
    std::allocator<int> a;
    int x = 5;
    int* p = a.address(x);
    assert(p == &x);
    return 0;
}
