#include <cassert>
#include <memory>

int main() {
    std::allocator<int> a;
    assert(a.max_size() > 0);
    return 0;
}
