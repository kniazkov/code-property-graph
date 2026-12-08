#include <cassert>
#include <iterator>
#include <list>

int main() {
    std::list<int> l;
    l.push_back(1);
    l.push_back(2);
    std::list<int>::iterator it = l.end();
    std::advance(it, -1);
    assert(*it == 2);
    return 0;
}
