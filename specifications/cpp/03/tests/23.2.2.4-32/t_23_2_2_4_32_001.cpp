#include <cassert>
#include <list>

int main() {
    std::list<int> l;
    for (int i = 5; i > 0; --i) l.push_back(i);
    l.sort();
    assert(l.front() == 1);
    assert(l.back() == 5);
    return 0;
}
