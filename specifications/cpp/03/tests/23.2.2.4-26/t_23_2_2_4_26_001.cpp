#include <cassert>
#include <list>

int main() {
    std::list<int> l;
    l.push_back(1);
    l.push_back(2);
    l.push_back(3);
    l.reverse();
    assert(l.front() == 3);
    assert(l.back() == 1);
    return 0;
}
