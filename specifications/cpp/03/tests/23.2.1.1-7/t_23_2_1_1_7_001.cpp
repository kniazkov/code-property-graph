#include <cassert>
#include <deque>
#include <list>

int main() {
    std::deque<int> d(2, 1);
    std::list<int> src;
    src.push_back(7);
    src.push_back(8);
    d.assign(src.begin(), src.end());
    assert(d.size() == 2);
    assert(d[0] == 7 && d[1] == 8);
    return 0;
}
