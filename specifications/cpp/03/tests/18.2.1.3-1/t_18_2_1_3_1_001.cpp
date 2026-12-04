#include <cassert>
#include <limits>

int main() {
    assert(std::round_indeterminate == -1);
    assert(std::round_toward_zero == 0);
    assert(std::round_to_nearest == 1);
    assert(std::round_toward_infinity == 2);
    assert(std::round_toward_neg_infinity == 3);
    return 0;
}
