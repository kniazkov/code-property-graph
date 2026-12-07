#include <cassert>
#include <vector>

int main() {
    std::vector<int> v(3, 1);
    v.reserve(20);
    assert(v.size() == 3);
    return 0;
}
