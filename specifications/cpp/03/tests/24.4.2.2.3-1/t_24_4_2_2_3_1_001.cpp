#include <cassert>
#include <iterator>
#include <vector>

int main() {
    std::vector<int> v;
    std::back_insert_iterator<std::vector<int> > it(v);
    std::back_insert_iterator<std::vector<int> >& ref = *it;
    ref = 3;
    assert(v.size() == 1);
    assert(v[0] == 3);
    return 0;
}
