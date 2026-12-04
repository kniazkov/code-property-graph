#include <cassert>
#include <limits>

int main() {
    assert(std::numeric_limits<int>::round_style == std::round_toward_zero);
    return 0;
}
