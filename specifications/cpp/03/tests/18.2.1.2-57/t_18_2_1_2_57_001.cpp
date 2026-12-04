#include <cassert>
#include <limits>

int main() {
    assert(!std::numeric_limits<double>::is_modulo);
    assert(std::numeric_limits<unsigned int>::is_modulo);
    return 0;
}
