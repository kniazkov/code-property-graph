#include <cassert>
#include <iterator>
#include <list>

int main() {
    std::list<int> l;
    std::front_insert_iterator<std::list<int> > it = std::front_inserter(l);
    *it = 9;
    assert(l.size() == 1);
    assert(l.front() == 9);
    return 0;
}
