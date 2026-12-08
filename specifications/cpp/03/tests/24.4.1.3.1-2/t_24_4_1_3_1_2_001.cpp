#include <cassert>
#include <iterator>
#include <vector>

int main() {
    std::vector<int> v;
    v.push_back(1);
    std::reverse_iterator<std::vector<int>::iterator> ri(v.end());
    assert(*ri == 1);
    return 0;
}
