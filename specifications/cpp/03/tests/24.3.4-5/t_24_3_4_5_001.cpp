#include <cassert>
#include <iterator>
#include <vector>

int main() {
    std::vector<int> v(2, 1);
    assert(std::distance(v.begin(), v.end()) == 2);
    return 0;
}
