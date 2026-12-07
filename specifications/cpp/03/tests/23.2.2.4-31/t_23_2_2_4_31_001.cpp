#include <cassert>
#include <list>
#include <utility>

struct cmp_first {
    bool operator()(const std::pair<int, int>& a, const std::pair<int, int>& b) const {
        return a.first < b.first;
    }
};

int main() {
    std::list<std::pair<int, int> > l;
    l.push_back(std::make_pair(1, 1));
    l.push_back(std::make_pair(1, 2));
    l.sort(cmp_first());
    assert(l.front().second == 1);
    return 0;
}
