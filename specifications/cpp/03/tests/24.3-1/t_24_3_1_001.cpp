#include <cassert>
#include <iterator>
#include <vector>

int main() {
    std::iterator_traits<std::vector<int>::iterator>::value_type x = 1;
    assert(x == 1);
    return 0;
}
