#include <cassert>
#include <map>
#include <set>

int main() {
    std::set<int> s;
    s.insert(1);
    std::multiset<int> ms;
    ms.insert(1);
    std::map<int, int> m;
    m[1] = 2;
    std::multimap<int, int> mm;
    mm.insert(std::make_pair(1, 2));
    assert(s.size() == 1 && ms.size() == 1 && m.size() == 1 && mm.size() == 1);
    return 0;
}
