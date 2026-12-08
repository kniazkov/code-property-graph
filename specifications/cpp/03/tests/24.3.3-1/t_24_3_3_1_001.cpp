#include <cassert>
#include <iterator>

int main() {
    std::forward_iterator_tag f;
    std::input_iterator_tag& i = f;
    (void)i;
    std::random_access_iterator_tag r;
    std::bidirectional_iterator_tag& b = r;
    (void)b;
    assert(true);
    return 0;
}
