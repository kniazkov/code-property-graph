#include <cassert>
#include <limits>

int main() {
    assert(std::numeric_limits<int>::is_integer);
    assert(!std::numeric_limits<double>::is_integer);
    return 0;
}
