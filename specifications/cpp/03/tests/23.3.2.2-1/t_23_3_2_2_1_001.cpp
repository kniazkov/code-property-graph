#include <cassert>
#include <map>

int main() {
    std::multimap<int, int> m;
    m.insert(std::make_pair(1, 10));
    std::multimap<int, int>::iterator i = m.find(1);
    std::multimap<int, int>::const_iterator ci = m.find(1);
    assert(i->second == 10);
    assert(ci->second == 10);
    return 0;
}
