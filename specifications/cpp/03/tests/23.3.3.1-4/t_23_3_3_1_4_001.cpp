#include <cassert>
#include <set>
#include <vector>

int main() {
    std::vector<int> src;
    src.push_back(1);
    src.push_back(2);
    std::set<int> s(src.begin(), src.end());
    assert(s.size() == 2);
    return 0;
}
