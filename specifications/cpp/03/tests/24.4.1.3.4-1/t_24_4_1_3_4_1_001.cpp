#include <cassert>
#include <iterator>
#include <utility>
#include <vector>

int main() {
    std::vector<std::pair<int, int> > v;
    v.push_back(std::make_pair(1, 2));
    std::reverse_iterator<std::vector<std::pair<int, int> >::iterator> ri(v.end());
    assert(ri->first == 1);
    assert(ri->second == 2);
    return 0;
}
