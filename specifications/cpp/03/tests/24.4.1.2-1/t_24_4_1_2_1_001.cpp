#include <cassert>
#include <iterator>
#include <list>

int main() {
    std::list<int> l;
    l.push_back(1);
    l.push_back(2);
    std::reverse_iterator<std::list<int>::iterator> ri(l.end());
    assert(*ri == 2);
    return 0;
}
