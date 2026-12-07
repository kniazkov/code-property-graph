#include <cassert>
#include <list>

int main() {
    std::list<int> l;
    l.push_back(3);
    l.push_back(1);
    l.push_back(2);
    l.sort();
    assert(l.front() == 1);
    return 0;
}
