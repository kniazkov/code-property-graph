#include <cassert>
#include <vector>

int main() {
    std::vector<int> v(2, 1);
    v.resize(4, 9);
    assert(v.size() == 4);
    assert(v[3] == 9);
    v.resize(1);
    assert(v.size() == 1);
    return 0;
}
