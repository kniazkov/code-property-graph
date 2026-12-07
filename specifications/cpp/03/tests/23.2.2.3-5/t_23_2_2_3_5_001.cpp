#include <cassert>
#include <list>

int main() {
    std::list<int> l;
    l.push_back(1);
    l.push_back(2);
    l.push_back(3);
    l.erase(l.begin(), l.end());
    assert(l.empty());
    return 0;
}
