#include <cassert>
#include <vector>

int main() {
    std::vector<int> v;
    v.reserve(5);
    std::vector<int>::size_type cap = v.capacity();
    v.push_back(1);
    v.push_back(2);
    assert(v.capacity() == cap);
    return 0;
}
