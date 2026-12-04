#include <cassert>
#include <limits>

int main() {
    assert(std::numeric_limits<int>::is_integer);
    assert(std::numeric_limits<int>::radix >= 2);
    return 0;
}
