#include <cassert>
#include <vector>

int main() {
    std::vector<int> v;
    std::vector<int>::allocator_type a = v.get_allocator();
    (void)a;
    assert(v.empty());
    return 0;
}
