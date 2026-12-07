#include <cassert>
#include <map>
#include <set>
#include <utility>

int main() {
    std::set<int>::value_type sv = 1;
    std::map<int, int>::value_type mv = std::make_pair(1, 2);
    assert(sv == 1);
    assert(mv.first == 1 && mv.second == 2);
    return 0;
}
