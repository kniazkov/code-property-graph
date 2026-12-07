#include <cassert>
#include <list>

int main() {
    std::list<int> l(3, 7);
    assert(l.size() == 3);
    assert(l.front() == 7 && l.back() == 7);
    return 0;
}
