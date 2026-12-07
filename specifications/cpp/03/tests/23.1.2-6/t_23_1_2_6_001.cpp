#include <cassert>
#include <iterator>
#include <set>

int main() {
    std::set<int> s;
    s.insert(1);
    std::set<int>::iterator it = s.begin();
    ++it;
    assert(it == s.end());
    return 0;
}
