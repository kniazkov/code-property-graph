#include <cassert>
#include <iterator>
#include <vector>

int main() {
    std::iterator_traits<std::vector<int>::iterator>::difference_type d = 1;
    std::iterator_traits<std::vector<int>::iterator>::value_type v = 2;
    assert(d == 1);
    assert(v == 2);
    return 0;
}
