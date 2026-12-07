#include <cassert>
#include <list>

int main() {
    std::list<int> l;
    l.push_back(1);
    l.push_back(2);
    l.push_back(1);
    l.remove(1);
    assert(l.size() == 1);
    assert(l.front() == 2);
    return 0;
}
