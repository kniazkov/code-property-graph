#include <cassert>
#include <set>

int main() {
    std::set<int>::key_type k = 1;
    std::set<int>::value_type v = 1;
    assert(k == 1);
    assert(v == 1);
    return 0;
}
