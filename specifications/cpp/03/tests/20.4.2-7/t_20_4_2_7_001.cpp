#include <cassert>
#include <memory>

int main() {
    std::allocator<int> a;
    int* buf = a.allocate(2);
    std::raw_storage_iterator<int*, int> it(buf);
    std::raw_storage_iterator<int*, int> old = it++;
    *old = 7;
    *it = 8;
    assert(buf[0] == 7);
    assert(buf[1] == 8);
    a.destroy(buf);
    a.destroy(buf + 1);
    a.deallocate(buf, 2);
    return 0;
}
