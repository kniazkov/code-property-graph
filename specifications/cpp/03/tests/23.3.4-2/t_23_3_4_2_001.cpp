#include <cassert>
#include <set>

int main() {
    std::multiset<int>::key_type k = 1;
    std::multiset<int>::value_type v = 1;
    assert(k == 1);
    assert(v == 1);
    return 0;
}
