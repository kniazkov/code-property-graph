#include <cassert>
#include <memory>
#include <stdexcept>

int main() {
    std::allocator<int> a;
    int* p = a.allocate(1);
    a.deallocate(p, 1);
    std::logic_error e("bad");
    assert(e.what() != 0);
    return 0;
}
