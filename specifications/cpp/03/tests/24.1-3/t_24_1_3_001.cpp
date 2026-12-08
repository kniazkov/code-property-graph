#include <cassert>
#include <list>
#include <vector>

int main() {
    std::list<int> l;
    l.push_back(1);
    l.push_back(2);
    std::list<int>::iterator li = l.end();
    --li;
    assert(*li == 2);
    std::vector<int> v(2, 1);
    std::vector<int>::iterator vi = v.begin();
    vi += 1;
    assert(*vi == 1);
    return 0;
}
