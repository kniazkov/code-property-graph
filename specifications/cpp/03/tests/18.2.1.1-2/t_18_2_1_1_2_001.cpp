#include <cassert>
#include <limits>

struct X { };

int main() {
    assert(!std::numeric_limits<X>::is_specialized);
    assert(std::numeric_limits<X>::digits == 0);
    assert(!std::numeric_limits<X>::is_signed);
    return 0;
}
