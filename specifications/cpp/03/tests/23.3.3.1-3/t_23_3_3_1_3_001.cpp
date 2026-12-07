#include <cassert>
#include <set>
#include <vector>

int main() {
    std::vector<int> src;
    src.push_back(2);
    src.push_back(1);
    std::set<int> s(src.begin(), src.end());
    assert(s.size() == 2);
    assert(*s.begin() == 1);
    return 0;
}
