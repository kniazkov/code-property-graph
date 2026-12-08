#include <cassert>
#include <iterator>
#include <vector>

int main() {
    std::vector<int> v(3, 1);
    std::vector<int>::iterator it = v.begin();
    std::advance(it, 3);
    assert(it == v.end());
    assert(std::distance(v.begin(), v.end()) == 3);
    return 0;
}
