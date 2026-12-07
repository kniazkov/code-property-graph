#include <cassert>
#include <list>
#include <vector>

int main() {
    std::vector<int> src(4, 9);
    std::list<int> l(src.begin(), src.end());
    assert(l.size() == 4);
    return 0;
}
