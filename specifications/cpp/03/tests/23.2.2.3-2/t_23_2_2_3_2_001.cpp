#include <cassert>
#include <list>

int main() {
    std::list<int> l;
    l.push_back(1);
    l.insert(l.end(), 2);
    assert(l.size() == 2);
    return 0;
}
