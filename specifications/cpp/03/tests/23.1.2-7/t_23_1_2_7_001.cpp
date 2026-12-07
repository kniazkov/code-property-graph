#include <cassert>
#include <map>
#include <set>

int main() {
    typedef std::set<int> X;
    X a;
    a.insert(1);
    X::key_type k = 1;
    X::key_compare c;
    assert(a.count(k) == 1);
    assert(c(k, k) == false);
    return 0;
}
