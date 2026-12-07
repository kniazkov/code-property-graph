#include <cassert>
#include <set>

int main() {
    std::set<int> s;
    s.insert(1);
    s.insert(1);
    assert(s.size() == 1);
    std::multiset<int> ms;
    ms.insert(1);
    ms.insert(1);
    assert(ms.size() == 2);
    return 0;
}
