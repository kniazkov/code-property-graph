#include <cassert>
#include <limits>

int main() {
    if (std::numeric_limits<double>::is_iec559) {
        double n = std::numeric_limits<double>::signaling_NaN();
        assert(!(n == n));
    }
    return 0;
}
