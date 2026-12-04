#include <cassert>
#include <vector>
#include <algorithm>

int main() {
    std::vector<int> v;
    v.push_back(3);
    v.push_back(1);
    std::sort(v.begin(), v.end());
    assert(v[0] == 1);
    assert(v[1] == 3);
    return 0;
}
