#include <cassert>
#include <vector>

int main() {
    std::vector<int> v;
    assert(v.begin() == v.end());
    v.push_back(5);
    assert(*v.begin() == 5);
    assert(v.begin() + 1 == v.end());
    return 0;
}
