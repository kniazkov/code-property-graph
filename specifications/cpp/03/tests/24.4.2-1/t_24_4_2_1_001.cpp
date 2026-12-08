#include <cassert>
#include <iterator>
#include <vector>

int main() {
    std::vector<int> v;
    std::back_insert_iterator<std::vector<int> > it(v);
    *it = 1;
    assert(v.size() == 1);
    assert(v[0] == 1);
    return 0;
}
