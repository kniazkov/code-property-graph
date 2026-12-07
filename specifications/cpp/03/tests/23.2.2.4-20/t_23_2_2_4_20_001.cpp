#include <cassert>
#include <list>

int main() {
    std::list<int> l;
    l.push_back(1);
    l.push_back(1);
    l.unique();
    assert(l.size() == 1);
    return 0;
}
