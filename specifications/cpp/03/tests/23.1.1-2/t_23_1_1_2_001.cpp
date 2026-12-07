#include <cassert>
#include <deque>
#include <list>
#include <vector>

int main() {
    std::vector<int> v;
    v.push_back(1);
    std::list<int> l;
    l.push_front(1);
    std::deque<int> d;
    d.push_front(1);
    d.push_back(2);
    assert(v.size() == 1 && l.size() == 1 && d.size() == 2);
    return 0;
}
