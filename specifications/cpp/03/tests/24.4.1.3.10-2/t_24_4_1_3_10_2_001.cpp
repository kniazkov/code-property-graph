#include <cassert>
#include <iterator>
#include <vector>

int main() {
    std::vector<int> v;
    v.push_back(1);
    v.push_back(2);
    std::reverse_iterator<std::vector<int>::iterator> ri(v.begin() + 1);
    std::reverse_iterator<std::vector<int>::iterator>& ref = (ri -= 1);
    assert(*ref == 2);
    return 0;
}
