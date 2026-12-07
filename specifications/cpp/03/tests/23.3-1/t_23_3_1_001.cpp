#include <cassert>
#include <map>
#include <set>

int main() {
    std::map<int, int> m;
    std::set<int> s;
    assert(m.empty() && s.empty());
    return 0;
}
