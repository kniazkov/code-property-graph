#include <cassert>
#include <list>

int main() {
    std::list<int> l;
    l.push_back(1);
    l.assign(3, 5);
    assert(l.size() == 3);
    assert(l.front() == 5 && l.back() == 5);
    return 0;
}
