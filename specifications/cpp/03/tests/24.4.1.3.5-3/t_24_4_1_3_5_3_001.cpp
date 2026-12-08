#include <cassert>
#include <iterator>
#include <vector>

int main() {
    std::vector<int> v;
    v.push_back(1);
    v.push_back(2);
    std::reverse_iterator<std::vector<int>::iterator> ri(v.end());
    std::reverse_iterator<std::vector<int>::iterator> old = ri++;
    assert(*old == 2);
    assert(*ri == 1);
    return 0;
}
