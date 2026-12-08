#include <cassert>
#include <iterator>
#include <list>

int main() {
    std::list<int> l;
    std::front_insert_iterator<std::list<int> > it(l);
    std::front_insert_iterator<std::list<int> >& ref = ++it;
    ref = 4;
    assert(l.size() == 1);
    assert(l.front() == 4);
    return 0;
}
