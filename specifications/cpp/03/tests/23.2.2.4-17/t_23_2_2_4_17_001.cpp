#include <cassert>
#include <list>

int main() {
    std::list<int> l;
    l.push_back(1);
    l.push_back(2);
    l.push_back(1);
    l.push_back(3);
    l.remove(1);
    std::list<int>::iterator it = l.begin();
    assert(*it == 2);
    ++it;
    assert(*it == 3);
    return 0;
}
