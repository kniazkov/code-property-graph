#include <cassert>
#include <iterator>

struct my_it : std::iterator<std::forward_iterator_tag, int> {};

int main() {
    my_it::value_type v = 1;
    assert(v == 1);
    return 0;
}
