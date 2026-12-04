#include <cassert>
#include <limits>
#include <climits>
#include <cfloat>

int main() {
    assert(CHAR_BIT >= 8);
    assert(std::numeric_limits<int>::is_specialized);
    assert(FLT_RADIX >= 2);
    return 0;
}
