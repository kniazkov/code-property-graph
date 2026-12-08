#include <cassert>
#include <iterator>
#include <vector>

int main() {
    std::vector<int> v;
    v.push_back(1);
    std::reverse_iterator<std::vector<int>::iterator> ri(v.end());
    std::reverse_iterator<std::vector<int>::const_iterator> rci(ri);
    assert(*rci == 1);
    return 0;
}
