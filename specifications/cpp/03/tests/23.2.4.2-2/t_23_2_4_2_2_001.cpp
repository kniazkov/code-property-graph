#include <cassert>
#include <vector>

int main() {
    std::vector<int> v;
    v.reserve(10);
    assert(v.capacity() >= 10);
    return 0;
}
