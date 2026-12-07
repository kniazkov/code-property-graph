#include <cassert>
#include <set>

int main() {
    std::set<int> s;
    s.insert(1);
    s.insert(1);
    assert(s.size() == 1);
    return 0;
}
