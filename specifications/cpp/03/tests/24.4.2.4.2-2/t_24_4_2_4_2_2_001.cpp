#include <cassert>
#include <iterator>
#include <list>

int main() {
    std::list<int> l;
    std::front_insert_iterator<std::list<int> > it(l);
    std::front_insert_iterator<std::list<int> >& ref = (it = 1);
    assert(l.size() == 1);
    (void)ref;
    return 0;
}
