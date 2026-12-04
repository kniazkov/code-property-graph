#include <cassert>
#include <limits>

int main() {
    assert(std::numeric_limits<int>::is_signed);
    assert(!std::numeric_limits<unsigned int>::is_signed);
    return 0;
}
