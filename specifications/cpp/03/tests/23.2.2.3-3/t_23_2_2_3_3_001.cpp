#include <cassert>
#include <list>

int main() {
    std::list<int> l;
    l.push_back(1);
    l.push_back(2);
    l.push_back(3);
    std::list<int>::iterator it = l.begin();
    ++it;
    std::list<int>::iterator it3 = it;
    ++it3;
    l.erase(it);
    assert(*it3 == 3);
    return 0;
}
