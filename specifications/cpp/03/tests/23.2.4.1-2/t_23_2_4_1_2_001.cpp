#include <cassert>
#include <vector>

int main() {
    std::vector<int> v(2, 1);
    std::vector<int> src;
    src.push_back(7);
    src.push_back(8);
    v.assign(src.begin(), src.end());
    assert(v.size() == 2);
    assert(v[0] == 7 && v[1] == 8);
    return 0;
}
