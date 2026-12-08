#include <cassert>
#include <iterator>
#include <vector>

int main() {
    std::vector<int> v;
    v.push_back(1);
    v.push_back(2);
    v.push_back(3);
    std::reverse_iterator<std::vector<int>::iterator> ri(v.end());
    std::reverse_iterator<std::vector<int>::iterator> r2 = ri + 2;
    assert(*r2 == 1);
    return 0;
}
