#include <cassert>
#include <set>
#include <vector>

int main() {
    std::vector<int> src;
    src.push_back(1);
    src.push_back(2);
    std::multiset<int> m(src.begin(), src.end());
    assert(m.size() == 2);
    return 0;
}
