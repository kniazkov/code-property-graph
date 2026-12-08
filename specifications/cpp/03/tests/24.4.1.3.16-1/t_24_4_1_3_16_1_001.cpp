#include <cassert>
#include <iterator>
#include <vector>

int main() {
    std::vector<int> v;
    v.push_back(1);
    std::reverse_iterator<std::vector<int>::iterator> a(v.begin());
    std::reverse_iterator<std::vector<int>::iterator> b(v.end());
    assert(a >= b);
    std::reverse_iterator<std::vector<int>::iterator> c(v.begin());
    assert(a >= c);
    return 0;
}
