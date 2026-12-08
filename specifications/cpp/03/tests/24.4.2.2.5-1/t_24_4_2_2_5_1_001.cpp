#include <cassert>
#include <iterator>
#include <vector>

int main() {
    std::vector<int> v;
    std::back_insert_iterator<std::vector<int> > it = std::back_inserter(v);
    *it = 9;
    assert(v.size() == 1);
    assert(v[0] == 9);
    return 0;
}
