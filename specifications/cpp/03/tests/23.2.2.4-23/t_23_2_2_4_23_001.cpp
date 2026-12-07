#include <cassert>
#include <list>

int main() {
    std::list<int> a;
    a.push_back(1);
    a.push_back(3);
    std::list<int> b;
    b.push_back(2);
    b.push_back(4);
    a.merge(b);
    std::list<int>::iterator it = a.begin();
    assert(*it == 1); ++it;
    assert(*it == 2); ++it;
    assert(*it == 3); ++it;
    assert(*it == 4);
    return 0;
}
