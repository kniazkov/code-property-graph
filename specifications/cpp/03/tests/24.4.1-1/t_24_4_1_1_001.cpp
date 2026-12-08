#include <cassert>
#include <iterator>
#include <vector>

int main() {
    std::vector<int> v;
    v.push_back(1);
    v.push_back(2);
    v.push_back(3);
    std::reverse_iterator<std::vector<int>::iterator> ri(v.end());
    assert(*ri == 3);
    assert(&*ri == &v[2]);
    return 0;
}
