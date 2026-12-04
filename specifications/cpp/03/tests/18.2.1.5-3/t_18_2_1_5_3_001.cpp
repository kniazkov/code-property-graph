#include <cassert>
#include <limits>

int main() {
    assert(std::numeric_limits<bool>::digits == 1);
    assert(!std::numeric_limits<bool>::is_signed);
    assert(std::numeric_limits<bool>::is_integer);
    assert(std::numeric_limits<bool>::min() == false);
    assert(std::numeric_limits<bool>::max() == true);
    return 0;
}
