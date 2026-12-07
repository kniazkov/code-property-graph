#include <cassert>
#include <memory>

int main() {
    std::allocator<int> a;
    std::allocator<double> b;
    assert(!(a != b));
    return 0;
}
