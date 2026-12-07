#include <cassert>
#include <list>

int main() {
    std::list<int> l;
    l.push_back(1);
    l.assign(2, 5);
    assert(l.size() == 2);
    assert(l.front() == 5);
    return 0;
}
