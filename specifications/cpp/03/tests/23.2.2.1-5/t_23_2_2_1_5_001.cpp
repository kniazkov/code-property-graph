#include <cassert>
#include <list>
#include <vector>

int main() {
    std::vector<int> src;
    src.push_back(1);
    src.push_back(2);
    std::list<int> l(src.begin(), src.end());
    assert(l.size() == 2);
    assert(l.front() == 1 && l.back() == 2);
    return 0;
}
