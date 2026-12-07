#include <cassert>
#include <set>

int main() {
    std::set<int> s;
    s.insert(1);
    s.insert(2);
    std::set<int>::iterator i = s.begin();
    std::set<int>::iterator j = i;
    ++j;
    assert(s.value_comp()(*i, *j) != false);
    return 0;
}
