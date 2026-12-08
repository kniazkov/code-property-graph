#include <cassert>
#include <iterator>

int main() {
    std::iterator_traits<int*>::value_type x = 5;
    std::iterator_traits<int*>::difference_type d = 1;
    assert(x == 5);
    assert(d == 1);
    return 0;
}
