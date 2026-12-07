#include <cassert>
#include <map>
#include <utility>

int main() {
    std::multimap<int, int>::key_type k = 1;
    std::multimap<int, int>::value_type v = std::make_pair(1, 2);
    assert(k == 1);
    assert(v.first == 1 && v.second == 2);
    return 0;
}
