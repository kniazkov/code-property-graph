#include <cassert>
#include <iterator>
#include <vector>

int main() {
    std::vector<int> v;
    v.push_back(1);
    std::reverse_iterator<std::vector<int>::iterator> a(v.end());
    std::reverse_iterator<std::vector<int>::iterator> b(v.begin());
    assert(a != b);
    return 0;
}
