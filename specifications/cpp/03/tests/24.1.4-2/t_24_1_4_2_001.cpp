#include <cassert>
#include <list>

int main() {
    std::list<int> l;
    l.push_back(1);
    l.push_back(2);
    std::list<int>::iterator it = l.begin();
    ++it;
    assert(*it == 2);
    --it;
    assert(*it == 1);
    return 0;
}
