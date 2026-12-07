#include <cassert>
#include <list>

int main() {
    std::list<int> l;
    l.push_back(1);
    l.reverse();
    assert(l.size() == 1);
    return 0;
}
