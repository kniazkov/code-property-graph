#include <cassert>
#include <iterator>
#include <vector>

int main() {
    std::vector<int> v;
    v.push_back(1);
    v.push_back(3);
    std::insert_iterator<std::vector<int> > it(v, v.begin() + 1);
    std::insert_iterator<std::vector<int> >& ref = (it = 2);
    assert(v.size() == 3);
    assert(v[1] == 2);
    (void)ref;
    return 0;
}
