#include <cassert>
#include <memory>

int main() {
    std::allocator<int> a;
    int* buf = a.allocate(1);
    std::raw_storage_iterator<int*, int> it(buf);
    std::raw_storage_iterator<int*, int>& r = *it;
    assert(&r == &it);
    a.deallocate(buf, 1);
    return 0;
}
