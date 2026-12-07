#include <cassert>
#include <deque>
#include <list>

int main() {
    std::list<int> src;
    src.push_back(1);
    src.push_back(2);
    std::deque<int> d(src.begin(), src.end());
    assert(d.size() == 2);
    assert(d[0] == 1 && d[1] == 2);
    return 0;
}
