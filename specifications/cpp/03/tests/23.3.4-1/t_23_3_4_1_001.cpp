#include <cassert>
#include <set>

int main() {
    std::multiset<int> s;
    s.insert(1);
    s.insert(1);
    assert(s.size() == 2);
    return 0;
}
