#include <cassert>
#include <list>

int main() {
    std::list<int> l(2, 1);
    l.resize(4, 9);
    assert(l.size() == 4);
    assert(l.back() == 9);
    l.resize(1);
    assert(l.size() == 1);
    return 0;
}
