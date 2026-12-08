#include <cassert>
#include <iterator>
#include <vector>

int main() {
    std::vector<int> v;
    v.push_back(1);
    v.push_back(2);
    std::reverse_iterator<std::vector<int>::iterator> ri(v.begin() + 1);
    std::reverse_iterator<std::vector<int>::iterator> r2 = ri - 1;
    assert(*r2 == 2);
    return 0;
}
