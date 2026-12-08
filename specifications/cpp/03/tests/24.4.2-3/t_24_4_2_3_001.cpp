#include <cassert>
#include <iterator>
#include <list>
#include <vector>

int main() {
    std::list<int> l;
    *std::front_inserter(l) = 1;
    *std::front_inserter(l) = 2;
    assert(l.front() == 2);
    std::vector<int> v;
    v.push_back(1);
    v.push_back(3);
    std::insert_iterator<std::vector<int> > ii(v, v.begin() + 1);
    *ii = 2;
    assert(v[1] == 2);
    return 0;
}
