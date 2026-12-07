#include <cassert>
#include <memory>

int main() {
    std::allocator<int> a;
    int* buf = a.allocate(1);
    std::raw_storage_iterator<int*, int> it(buf);
    *it = 5;
    assert(buf[0] == 5);
    a.destroy(buf);
    a.deallocate(buf, 1);
    return 0;
}
