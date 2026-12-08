#include <cassert>
#include <iterator>
#include <vector>

int main() {
    std::vector<int> v(4, 1);
    assert(std::distance(v.begin(), v.end()) == 4);
    return 0;
}
