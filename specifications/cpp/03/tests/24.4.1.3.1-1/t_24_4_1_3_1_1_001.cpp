#include <cassert>
#include <iterator>
#include <vector>

int main() {
    std::reverse_iterator<std::vector<int>::iterator> ri;
    (void)ri;
    assert(true);
    return 0;
}
