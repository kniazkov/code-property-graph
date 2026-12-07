#include <cassert>
#include <list>

int main() {
    std::list<int> l(5, 1);
    assert(l.size() == 5);
    return 0;
}
