#include <cassert>
#include <list>

int main() {
    std::list<int> l;
    l.push_back(1);
    l.push_back(1);
    l.push_back(2);
    l.unique();
    assert(l.size() == 2);
    return 0;
}
