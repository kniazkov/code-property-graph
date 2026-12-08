#include <cassert>
#include <iterator>
#include <vector>

int main() {
    std::vector<int> v;
    v.push_back(1);
    std::vector<int>::iterator it = v.begin();
    std::vector<int>::difference_type d = v.end() - it;
    assert(*it == 1);
    assert(d == 1);
    return 0;
}
