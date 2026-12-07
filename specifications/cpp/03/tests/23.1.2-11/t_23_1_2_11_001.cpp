#include <cassert>
#include <set>

int main() {
    std::set<int> a;
    a.insert(2);
    a.insert(1);
    std::set<int> b(a);
    assert(*b.begin() == 1);
    return 0;
}
