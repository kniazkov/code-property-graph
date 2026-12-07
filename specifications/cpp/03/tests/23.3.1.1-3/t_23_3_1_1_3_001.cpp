#include <cassert>
#include <map>
#include <utility>
#include <vector>

int main() {
    std::vector<std::pair<const int, int> > src;
    src.push_back(std::make_pair(1, 10));
    src.push_back(std::make_pair(2, 20));
    std::map<int, int> m(src.begin(), src.end());
    assert(m.size() == 2);
    assert(m[1] == 10);
    return 0;
}
