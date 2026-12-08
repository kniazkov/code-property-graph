#include <cassert>
#include <iterator>
#include <vector>

int main() {
    std::reverse_iterator<std::vector<int>::iterator> ri;
    (void)ri;
    std::vector<int> v(1, 1);
    std::reverse_iterator<std::vector<int>::iterator> r2(v.end());
    assert(*r2 == 1);
    return 0;
}
