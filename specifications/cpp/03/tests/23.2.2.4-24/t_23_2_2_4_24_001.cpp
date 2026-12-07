#include <cassert>
#include <list>

int main() {
    std::list<int> a;
    a.push_back(1);
    std::list<int> b;
    b.push_back(1);
    a.merge(b);
    assert(a.size() == 2);
    assert(b.empty());
    return 0;
}
