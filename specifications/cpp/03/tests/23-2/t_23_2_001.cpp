#include <cassert>
#include <list>
#include <map>
#include <vector>

int main() {
    std::vector<int> v;
    std::list<int> l;
    std::map<int, int> m;
    assert(v.empty() && l.empty() && m.empty());
    return 0;
}
