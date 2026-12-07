#include <cassert>
#include <map>

int main() {
    std::multimap<int, int> m;
    m.insert(std::make_pair(1, 10));
    m.insert(std::make_pair(1, 20));
    assert(m.size() == 2);
    return 0;
}
