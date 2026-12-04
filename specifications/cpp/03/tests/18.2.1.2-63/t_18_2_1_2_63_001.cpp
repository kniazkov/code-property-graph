#include <cassert>
#include <limits>

int main() {
    std::float_round_style s = std::numeric_limits<double>::round_style;
    assert(s >= std::round_indeterminate && s <= std::round_toward_neg_infinity);
    return 0;
}
