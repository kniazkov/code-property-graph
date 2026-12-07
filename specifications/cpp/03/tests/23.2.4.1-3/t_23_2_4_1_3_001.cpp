#include <cassert>
#include <vector>

int main() {
    std::vector<int> v;
    v.push_back(1);
    v.assign(3, 5);
    assert(v.size() == 3);
    assert(v[0] == 5 && v[2] == 5);
    return 0;
}
