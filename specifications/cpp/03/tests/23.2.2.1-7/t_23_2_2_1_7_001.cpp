#include <cassert>
#include <list>
#include <vector>

int main() {
    std::list<int> l(2, 1);
    std::vector<int> src;
    src.push_back(7);
    src.push_back(8);
    l.assign(src.begin(), src.end());
    assert(l.size() == 2);
    assert(l.front() == 7 && l.back() == 8);
    return 0;
}
