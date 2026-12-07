#include <cassert>
#include <map>
#include <utility>
#include <vector>

int main() {
    std::vector<std::pair<const int, int> > src;
    src.push_back(std::make_pair(1, 10));
    src.push_back(std::make_pair(1, 20));
    std::multimap<int, int> m(src.begin(), src.end());
    assert(m.size() == 2);
    return 0;
}
