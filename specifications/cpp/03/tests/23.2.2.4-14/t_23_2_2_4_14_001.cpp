#include <cassert>
#include <list>

int main() {
    std::list<int> l;
    l.push_back(1);
    l.push_back(2);
    l.push_back(3);
    std::list<int>::iterator first = l.begin();
    ++first;
    l.splice(l.begin(), l, first, l.end());
    assert(l.front() == 2);
    return 0;
}
