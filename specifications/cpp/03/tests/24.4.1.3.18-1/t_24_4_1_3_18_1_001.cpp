#include <cassert>
#include <iterator>
#include <vector>

int main() {
    std::vector<int> v;
    v.push_back(1);
    v.push_back(2);
    v.push_back(3);
    std::reverse_iterator<std::vector<int>::iterator> a(v.begin());
    std::reverse_iterator<std::vector<int>::iterator> b(v.end());
    assert(a - b == 3);
    return 0;
}
