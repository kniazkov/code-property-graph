#include <cassert>
#include <list>

int main() {
    std::list<int> a;
    a.push_back(1);
    std::list<int> b;
    b.push_back(2);
    b.push_back(3);
    a.splice(a.end(), b, b.begin());
    assert(a.size() == 2);
    assert(b.size() == 1);
    assert(a.back() == 2);
    return 0;
}
