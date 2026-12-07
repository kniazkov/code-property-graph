#include <cassert>
#include <map>

int main() {
    std::map<int, int> m;
    m[1] = 10;
    std::map<int, int>::iterator i = m.find(1);
    std::map<int, int>::const_iterator ci = m.find(1);
    assert(i->second == 10);
    assert(ci->second == 10);
    return 0;
}
